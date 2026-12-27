from contextlib import asynccontextmanager
from datetime import datetime, timezone
from enum import StrEnum
import asyncio
import base64
import hashlib
import hmac
import json
import logging
from typing import Any

import httpx
from aiokafka import AIOKafkaProducer
from fastapi import FastAPI, HTTPException, Query, Request, Response, status
from pydantic import BaseModel, Field
from pymongo import ASCENDING, ReturnDocument
from pymongo.asynchronous.mongo_client import AsyncMongoClient
from prometheus_client import CONTENT_TYPE_LATEST, Counter, Histogram, generate_latest

from .config import settings

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("registration")
REQUESTS = Counter("campuslife_http_requests_total", "HTTP requests", ["method", "path", "status"])
LATENCY = Histogram("campuslife_http_request_duration_seconds", "HTTP latency", ["method", "path"])
CONFIRMED = Counter("campuslife_registrations_confirmed_total", "Confirmed registrations")
KAFKA_PUBLISHED = Counter("campuslife_kafka_events_published_total", "Published Kafka events")
KAFKA_FAILURES = Counter("campuslife_kafka_publish_failures_total", "Kafka publish failures")


class RegistrationStatus(StrEnum):
    CONFIRMED = "CONFIRMED"
    CANCELLED = "CANCELLED"


class RegistrationCreate(BaseModel):
    studentId: int = Field(gt=0)
    eventId: int = Field(gt=0)


class RegistrationView(BaseModel):
    id: str
    studentId: int
    eventId: int
    registrationDate: datetime
    status: RegistrationStatus


mongo: AsyncMongoClient | None = None
db: Any = None
http: httpx.AsyncClient | None = None
kafka: AIOKafkaProducer | None = None
kafka_available = False
outbox_task: asyncio.Task | None = None
eureka_task: asyncio.Task | None = None


def view(doc: dict) -> RegistrationView:
    return RegistrationView(
        id=str(doc["_id"]), studentId=doc["studentId"], eventId=doc["eventId"],
        registrationDate=doc["registrationDate"], status=doc["status"],
    )


async def dispatch_outbox() -> None:
    """Retry durable outbox entries; Kafka outages never erase confirmations."""
    global kafka, kafka_available
    while True:
        try:
            if kafka is None:
                candidate = AIOKafkaProducer(bootstrap_servers=settings.kafka_bootstrap_servers, acks="all", enable_idempotence=True)
                try:
                    await candidate.start()
                    kafka = candidate
                    kafka_available = True
                except asyncio.CancelledError:
                    await candidate.stop()
                    raise
                except Exception:
                    try:
                        await candidate.stop()
                    except Exception:
                        pass
                    kafka = None
                    kafka_available = False
                    logger.warning("Kafka still unavailable; outbox remains queued", exc_info=True)
            # Repair the narrow crash window between inserting a registration and its outbox row.
            async for registration in db.registrations.find({"status": RegistrationStatus.CONFIRMED.value}).limit(100):
                reg_id = str(registration["_id"])
                if await db.outbox.find_one({"registrationId": reg_id}, {"_id": 1}) is None:
                    await db.outbox.update_one({"registrationId": reg_id}, {"$setOnInsert": {
                        "registrationId": reg_id, "createdAt": registration["registrationDate"], "publishedAt": None,
                        "payload": {"eventType": "RegistrationConfirmed", "registrationId": reg_id,
                                    "studentId": registration["studentId"], "eventId": registration["eventId"],
                                    "confirmedAt": registration["registrationDate"]},
                    }}, upsert=True)
            async for item in db.outbox.find({"publishedAt": None}).sort("createdAt", ASCENDING).limit(50):
                if kafka is None:
                    break
                try:
                    await kafka.send_and_wait(
                        settings.kafka_topic_registration_confirmed,
                        key=str(item["registrationId"]).encode(),
                        value=json.dumps(item["payload"], default=lambda d: d.isoformat()).encode(),
                    )
                    kafka_available = True
                    KAFKA_PUBLISHED.inc()
                    await db.outbox.update_one({"_id": item["_id"]}, {"$set": {"publishedAt": datetime.now(timezone.utc)}})
                except Exception:
                    kafka_available = False
                    KAFKA_FAILURES.inc()
                    logger.exception("Kafka publish failed; outbox entry retained")
                    break
        except asyncio.CancelledError:
            raise
        except Exception:
            logger.exception("Outbox dispatch iteration failed")
        await asyncio.sleep(2)


async def register_with_eureka() -> None:
    base = __import__("os").getenv("EUREKA_URL")
    if not base or __import__("os").getenv("EUREKA_ENABLED", "false").lower() != "true":
        return
    import os
    app_name = "MS-REGISTRATION-SERVICE"
    instance_id = f"ms-registration-service:{os.getenv('HOSTNAME', 'registration-service')}:{settings.port}"
    host = os.getenv("EUREKA_INSTANCE_HOST", "registration-service")
    payload = {"instance": {"instanceId": instance_id, "hostName": host, "app": app_name,
        "ipAddr": host, "status": "UP", "vipAddress": app_name.lower(),
        "port": {"$": settings.port, "@enabled": "true"},
        "securePort": {"$": 443, "@enabled": "false"},
        "dataCenterInfo": {"@class": "com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo", "name": "MyOwn"}}}
    while True:
        try:
            response = await http.put(f"{base.rstrip('/')}/apps/{app_name}/{instance_id}")
            if response.status_code == 404:
                response = await http.post(f"{base.rstrip('/')}/apps/{app_name}", json=payload,
                                           headers={"Accept": "application/json"})
            if response.status_code not in (200, 204):
                logger.warning("Eureka registration/heartbeat returned %s", response.status_code)
        except Exception:
            logger.warning("Eureka registration unavailable; retrying", exc_info=True)
        await asyncio.sleep(30)


@asynccontextmanager
async def lifespan(_: FastAPI):
    global mongo, db, http, kafka, kafka_available, outbox_task, eureka_task
    mongo = AsyncMongoClient(settings.mongo_url, serverSelectionTimeoutMS=2500)
    db = mongo[settings.mongo_database]
    await mongo.admin.command("ping")
    await db.registrations.create_index([("studentId", ASCENDING), ("eventId", ASCENDING), ("status", ASCENDING)])
    await db.registrations.create_index([("studentId", ASCENDING), ("eventId", ASCENDING)], unique=True, partialFilterExpression={"status": RegistrationStatus.CONFIRMED.value})
    await db.capacity.create_index([("eventId", ASCENDING)], unique=True)
    await db.outbox.create_index([("publishedAt", ASCENDING), ("createdAt", ASCENDING)])
    http = httpx.AsyncClient(timeout=settings.request_timeout_seconds)
    candidate = AIOKafkaProducer(bootstrap_servers=settings.kafka_bootstrap_servers, acks="all", enable_idempotence=True)
    try:
        await candidate.start()
        kafka = candidate
        kafka_available = True
    except asyncio.CancelledError:
        await candidate.stop()
        raise
    except Exception:
        logger.exception("Kafka unavailable at startup; confirmations will be queued for retry")
        try:
            await candidate.stop()
        except Exception:
            pass
        kafka = None
        kafka_available = False
    outbox_task = asyncio.create_task(dispatch_outbox())
    eureka_task = asyncio.create_task(register_with_eureka())
    yield
    outbox_task.cancel()
    eureka_task.cancel()
    try:
        await outbox_task
    except asyncio.CancelledError:
        pass
    try:
        await eureka_task
    except asyncio.CancelledError:
        pass
    if kafka is not None:
        await kafka.stop()
    await http.aclose()
    await mongo.close()


app = FastAPI(title="CampusLife Registration Service", version="1.0.0", lifespan=lifespan)


@app.middleware("http")
async def observe_requests(request: Request, call_next):
    path = request.url.path.split("/")
    label = "/" + "/".join(part if not part.isdigit() and len(part) != 24 else ":id" for part in path[1:3])
    with LATENCY.labels(request.method, label).time():
        response = await call_next(request)
    REQUESTS.labels(request.method, label, str(response.status_code)).inc()
    return response


def authenticated_role(request: Request) -> tuple[str, str]:
    auth = request.headers.get("authorization", "")
    secret = __import__("os").getenv("JWT_SECRET", "")
    if not auth.startswith("Bearer ") or len(secret) < 32:
        raise HTTPException(status_code=401, detail="Authentication required")
    try:
        token = auth[7:]
        header_part, payload_part, signature_part = token.split(".")
        signed = f"{header_part}.{payload_part}".encode()
        expected = hmac.new(secret.encode(), signed, hashlib.sha256).digest()
        actual = base64.urlsafe_b64decode(signature_part + "=" * (-len(signature_part) % 4))
        if not hmac.compare_digest(expected, actual):
            raise ValueError("bad signature")
        header = json.loads(base64.urlsafe_b64decode(header_part + "=" * (-len(header_part) % 4)))
        payload = json.loads(base64.urlsafe_b64decode(payload_part + "=" * (-len(payload_part) % 4)))
        if header.get("alg") != "HS256" or payload.get("iss") != "campuslife" or payload.get("exp", 0) <= datetime.now(timezone.utc).timestamp():
            raise ValueError("invalid claims")
        role, subject = payload.get("role"), str(payload.get("sub", ""))
        if role not in ("STUDENT", "ADMIN") or not subject:
            raise ValueError("invalid role")
        return role, subject
    except Exception as exc:
        raise HTTPException(status_code=401, detail="Invalid or expired access token") from exc


@app.get("/health")
async def health():
    global kafka_available
    try:
        await mongo.admin.command("ping")
        if kafka is not None and kafka_available:
            try:
                await asyncio.wait_for(kafka.client.fetch_all_metadata(), timeout=2.0)
            except Exception:
                kafka_available = False
        return {"status": "UP", "mongo": "UP", "kafka": "UP" if kafka_available else "DEGRADED"}
    except Exception as exc:
        raise HTTPException(status_code=503, detail="MongoDB unavailable") from exc


@app.get("/metrics", include_in_schema=False)
async def metrics():
    return Response(generate_latest(), media_type=CONTENT_TYPE_LATEST)


async def dependency_get(url: str, missing_detail: str, authorization: str = "") -> dict:
    try:
        response = await http.get(url, headers={"Authorization": authorization})
    except httpx.TimeoutException as exc:
        raise HTTPException(status_code=503, detail="Validation service timed out") from exc
    except httpx.RequestError as exc:
        raise HTTPException(status_code=503, detail="Validation service unavailable") from exc
    if response.status_code == 404:
        raise HTTPException(status_code=404, detail=missing_detail)
    if response.status_code >= 500:
        raise HTTPException(status_code=503, detail="Validation service unavailable")
    if response.is_error:
        raise HTTPException(status_code=503, detail="Validation service rejected validation")
    try:
        return response.json()
    except ValueError as exc:
        raise HTTPException(status_code=503, detail="Invalid response from validation service") from exc


@app.post("/registrations", response_model=RegistrationView, status_code=status.HTTP_201_CREATED)
async def create_registration(body: RegistrationCreate, request: Request):
    role, subject = authenticated_role(request)
    if role != "STUDENT" or subject != str(body.studentId):
        raise HTTPException(status_code=403, detail="Students can register only themselves")
    # Validate dependencies before any durable write.
    authorization = request.headers.get("authorization", "")
    student = await dependency_get(f"{settings.student_service_url}/students/{body.studentId}", "Student not found", authorization)
    if student.get("statut") != "ACTIF":
        raise HTTPException(status_code=409, detail="Student account is inactive")
    event = await dependency_get(f"{settings.event_service_url}/events/{body.eventId}/registration-info", "Event not found", authorization)
    if str(event.get("statut", "")).upper() != "OUVERT":
        raise HTTPException(status_code=409, detail="Event is closed")

    try:
        # Atomic per-event counter prevents concurrent requests from overselling seats.
        reservation = await db.capacity.find_one_and_update(
            {"eventId": body.eventId, "reserved": {"$lt": event["capaciteMax"]}},
            {"$inc": {"reserved": 1}}, return_document=ReturnDocument.AFTER,
        )
        if reservation is None:
            try:
                await db.capacity.insert_one({"eventId": body.eventId, "reserved": 1})
                reservation = {"eventId": body.eventId, "reserved": 1}
            except Exception as insert_error:
                if getattr(insert_error, "code", None) != 11000:
                    raise
                reservation = await db.capacity.find_one_and_update(
                    {"eventId": body.eventId, "reserved": {"$lt": event["capaciteMax"]}},
                    {"$inc": {"reserved": 1}}, return_document=ReturnDocument.AFTER,
                )
        if reservation is None:
            raise HTTPException(status_code=409, detail="Event is full")
        capacity_reserved = True

        now = datetime.now(timezone.utc)
        doc = {"studentId": body.studentId, "eventId": body.eventId, "registrationDate": now,
               "status": RegistrationStatus.CONFIRMED.value}
        inserted = await db.registrations.insert_one(doc)
        doc["_id"] = inserted.inserted_id
        await db.outbox.update_one({"registrationId": str(inserted.inserted_id)}, {"$setOnInsert": {
            "registrationId": str(inserted.inserted_id), "createdAt": now, "publishedAt": None,
            "payload": {"eventType": "RegistrationConfirmed", "registrationId": str(inserted.inserted_id),
                        "studentId": body.studentId, "eventId": body.eventId, "confirmedAt": now},
        }}, upsert=True)
        CONFIRMED.inc()
        return view(doc)
    except HTTPException:
        raise
    except Exception as exc:
        if locals().get("inserted") is not None:
            # Registration is durable; the repair loop will recreate/retry the outbox row.
            logger.exception("Registration saved; Kafka outbox repair will retry")
            return view(doc)
        # Ensure every failed write releases the capacity slot when it was acquired.
        try:
            if locals().get("capacity_reserved", False):
                await db.capacity.update_one({"eventId": body.eventId, "reserved": {"$gt": 0}}, {"$inc": {"reserved": -1}})
        except Exception:
            logger.exception("Capacity compensation failed")
        if getattr(exc, "code", None) == 11000:
            raise HTTPException(status_code=409, detail="Active registration already exists") from exc
        logger.exception("Registration persistence failed")
        raise HTTPException(status_code=503, detail="Registration could not be persisted") from exc


@app.get("/registrations/{registration_id}", response_model=RegistrationView)
async def get_registration(registration_id: str, request: Request):
    doc = await db.registrations.find_one({"_id": _object_id(registration_id)})
    if doc is None:
        raise HTTPException(status_code=404, detail="Registration not found")
    role, subject = authenticated_role(request)
    if role != "ADMIN" and subject != str(doc["studentId"]):
        raise HTTPException(status_code=403, detail="Registration belongs to another student")
    return view(doc)


def _object_id(value: str):
    from bson import ObjectId
    if not ObjectId.is_valid(value):
        raise HTTPException(status_code=404, detail="Registration not found")
    return ObjectId(value)


@app.get("/registrations/student/{student_id}", response_model=list[RegistrationView])
async def registrations_by_student(student_id: int, request: Request):
    role, subject = authenticated_role(request)
    if role != "ADMIN" and (role != "STUDENT" or subject != str(student_id)):
        raise HTTPException(status_code=403, detail="Students can view only their own registrations")
    return [view(item) async for item in db.registrations.find({"studentId": student_id}).sort("registrationDate", -1)]


@app.get("/registrations/event/{event_id}", response_model=list[RegistrationView])
async def registrations_by_event(event_id: int, request: Request):
    role, _ = authenticated_role(request)
    if role != "ADMIN":
        raise HTTPException(status_code=403, detail="Administrator role required")
    return [view(item) async for item in db.registrations.find({"eventId": event_id}).sort("registrationDate", -1)]


@app.get("/registrations/event/{event_id}/summary")
async def registrations_summary(event_id: int, request: Request):
    authenticated_role(request)
    total = await db.registrations.count_documents({"eventId": event_id, "status": RegistrationStatus.CONFIRMED.value})
    capacity = await db.capacity.find_one({"eventId": event_id})
    return {"eventId": event_id, "participants": total, "reserved": (capacity or {}).get("reserved", 0)}


@app.get("/registrations/events/summary")
async def registrations_summaries(request: Request, event_ids: list[int] = Query(alias="eventIds", min_length=1, max_length=100)):
    authenticated_role(request)
    ids = list(dict.fromkeys(event_ids))
    participant_counts: dict[int, int] = {}
    pipeline = [
        {"$match": {"eventId": {"$in": ids}, "status": RegistrationStatus.CONFIRMED.value}},
        {"$group": {"_id": "$eventId", "participants": {"$sum": 1}}},
    ]
    cursor = await db.registrations.aggregate(pipeline)
    async for row in cursor:
        participant_counts[int(row["_id"])] = int(row["participants"])
    capacity_rows = await db.capacity.find({"eventId": {"$in": ids}}, {"eventId": 1, "reserved": 1}).to_list(length=len(ids))
    reserved_counts = {int(row["eventId"]): int(row.get("reserved", 0)) for row in capacity_rows}
    return [{"eventId": event_id, "participants": participant_counts.get(event_id, 0),
             "reserved": reserved_counts.get(event_id, 0)} for event_id in ids]


@app.delete("/registrations/{registration_id}", status_code=status.HTTP_204_NO_CONTENT)
async def cancel_registration(registration_id: str, request: Request):
    from bson import ObjectId
    oid = _object_id(registration_id)
    role, subject = authenticated_role(request)
    owner = await db.registrations.find_one({"_id": oid}, {"studentId": 1})
    if owner is None:
        raise HTTPException(status_code=404, detail="Registration not found")
    if role != "ADMIN" and (role != "STUDENT" or subject != str(owner["studentId"])):
        raise HTTPException(status_code=403, detail="Registration belongs to another student")
    doc = await db.registrations.find_one_and_update(
        {"_id": oid, "status": RegistrationStatus.CONFIRMED.value},
        {"$set": {"status": RegistrationStatus.CANCELLED.value}}, return_document=ReturnDocument.BEFORE,
    )
    if doc is None:
        exists = await db.registrations.find_one({"_id": oid}, {"_id": 1})
        if exists is None:
            raise HTTPException(status_code=404, detail="Registration not found")
        return Response(status_code=status.HTTP_204_NO_CONTENT)
    await db.capacity.update_one({"eventId": doc["eventId"], "reserved": {"$gt": 0}}, {"$inc": {"reserved": -1}})
    return Response(status_code=status.HTTP_204_NO_CONTENT)
