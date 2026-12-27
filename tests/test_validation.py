import base64
import hashlib
import hmac
import json
import os
import unittest
from datetime import datetime, timedelta, timezone
from types import SimpleNamespace

import httpx
from starlette.requests import Request

from app import main


SECRET = "local-test-secret-that-is-more-than-thirty-two-characters"


def jwt(role="STUDENT", subject="42", expired=False):
    def encode(value):
        return base64.urlsafe_b64encode(json.dumps(value, separators=(",", ":")).encode()).decode().rstrip("=")
    header = encode({"alg": "HS256", "typ": "JWT"})
    payload = encode({"iss": "campuslife", "sub": subject, "role": role,
                      "exp": int((datetime.now(timezone.utc) + (timedelta(seconds=-1) if expired else timedelta(hours=1))).timestamp())})
    signed = f"{header}.{payload}"
    signature = base64.urlsafe_b64encode(hmac.new(SECRET.encode(), signed.encode(), hashlib.sha256).digest()).decode().rstrip("=")
    return f"{signed}.{signature}"


def request_for(token):
    return Request({"type": "http", "method": "GET", "path": "/", "headers": [(b"authorization", f"Bearer {token}".encode())], "query_string": b"", "server": ("test", 80), "client": ("test", 10), "scheme": "http", "http_version": "1.1"})


class RegistrationValidationTests(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        os.environ["JWT_SECRET"] = SECRET

    def test_student_and_admin_token_roles_are_read(self):
        self.assertEqual(main.authenticated_role(request_for(jwt())), ("STUDENT", "42"))
        self.assertEqual(main.authenticated_role(request_for(jwt("ADMIN", "admin@example.test"))), ("ADMIN", "admin@example.test"))

    def test_invalid_and_expired_tokens_are_rejected(self):
        valid = jwt()
        header, payload, signature = valid.split(".")
        altered_signature = ("A" if signature[0] != "A" else "B") + signature[1:]
        for token in (jwt(expired=True), f"{header}.{payload}.{altered_signature}", "not-a-jwt"):
            with self.subTest(token=token[:12]), self.assertRaises(main.HTTPException) as error:
                main.authenticated_role(request_for(token))
            self.assertEqual(error.exception.status_code, 401)

    async def test_missing_student_does_not_write_registration(self):
        async def responder(request):
            self.assertTrue(request.url.path.endswith("/students/404"))
            self.assertTrue(request.headers.get("Authorization", "").startswith("Bearer "))
            return httpx.Response(404, json={"message": "Student not found"})
        main.http = httpx.AsyncClient(transport=httpx.MockTransport(responder))
        main.db = None
        try:
            with self.assertRaises(main.HTTPException) as error:
                await main.create_registration(main.RegistrationCreate(studentId=404, eventId=1), request_for(jwt(subject="404")))
            self.assertEqual(error.exception.status_code, 404)
        finally:
            await main.http.aclose()

    async def test_student_cannot_register_another_students_id(self):
        main.db = None
        with self.assertRaises(main.HTTPException) as error:
            await main.create_registration(main.RegistrationCreate(studentId=43, eventId=1), request_for(jwt(subject="42")))
        self.assertEqual(error.exception.status_code, 403)

    async def test_summary_requires_authentication(self):
        request = Request({"type": "http", "method": "GET", "path": "/registrations/event/4/summary",
                           "headers": [], "query_string": b"", "server": ("test", 80),
                           "client": ("test", 10), "scheme": "http", "http_version": "1.1"})
        with self.assertRaises(main.HTTPException) as error:
            await main.registrations_summary(4, request)
        self.assertEqual(error.exception.status_code, 401)

    async def test_batch_summary_aggregates_counts_and_includes_zeroes(self):
        class Cursor:
            def __aiter__(self):
                async def rows():
                    yield {"_id": 8, "participants": 2}
                return rows()
        class Registrations:
            async def aggregate(self, pipeline):
                self.pipeline = pipeline
                return Cursor()
        class Capacity:
            def find(self, query, _projection):
                self.query = query
                class Result:
                    async def to_list(self, length):
                        self.length = length
                        return [{"eventId": 8, "reserved": 2}]
                return Result()
        registrations, capacity = Registrations(), Capacity()
        original_db = main.db
        main.db = SimpleNamespace(registrations=registrations, capacity=capacity)
        try:
            result = await main.registrations_summaries(request_for(jwt()), [8, 9, 8])
        finally:
            main.db = original_db
        self.assertEqual(result, [
            {"eventId": 8, "participants": 2, "reserved": 2},
            {"eventId": 9, "participants": 0, "reserved": 0},
        ])
        self.assertEqual(registrations.pipeline[0]["$match"]["eventId"]["$in"], [8, 9])

    async def test_validation_service_outage_returns_503(self):
        async def responder(_request):
            raise httpx.ConnectError("offline")
        main.http = httpx.AsyncClient(transport=httpx.MockTransport(responder))
        try:
            with self.assertRaises(main.HTTPException) as error:
                await main.dependency_get("http://student/students/42", "missing")
            self.assertEqual(error.exception.status_code, 503)
        finally:
            await main.http.aclose()

    async def test_health_reports_degraded_when_kafka_is_disconnected(self):
        class Admin:
            async def command(self, _name):
                return {"ok": 1}
        class Mongo:
            admin = Admin()

        original_mongo, original_kafka, original_available = main.mongo, main.kafka, main.kafka_available
        main.mongo, main.kafka, main.kafka_available = Mongo(), object(), False
        try:
            result = await main.health()
            self.assertEqual(result["status"], "UP")
            self.assertEqual(result["kafka"], "DEGRADED")
        finally:
            main.mongo, main.kafka, main.kafka_available = original_mongo, original_kafka, original_available

    async def test_health_marks_kafka_degraded_when_metadata_probe_fails(self):
        class Admin:
            async def command(self, _name):
                return {"ok": 1}
        class Client:
            async def fetch_all_metadata(self):
                raise OSError("broker unreachable")
        class Producer:
            client = Client()
        class Mongo:
            admin = Admin()

        original_mongo, original_kafka, original_available = main.mongo, main.kafka, main.kafka_available
        main.mongo, main.kafka, main.kafka_available = Mongo(), Producer(), True
        try:
            result = await main.health()
            self.assertEqual(result["status"], "UP")
            self.assertEqual(result["kafka"], "DEGRADED")
            self.assertFalse(main.kafka_available)
        finally:
            main.mongo, main.kafka, main.kafka_available = original_mongo, original_kafka, original_available


if __name__ == "__main__":
    unittest.main()
