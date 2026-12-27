import asyncio
import os
import unittest
from types import SimpleNamespace
from unittest.mock import patch

import httpx
from bson import ObjectId

from app import main
from test_validation import SECRET, jwt, request_for


class DuplicateKey(Exception):
    code = 11000


class MemoryCapacity:
    def __init__(self):
        self.rows = {}
        self.lock = asyncio.Lock()

    async def find_one_and_update(self, query, update, **_kwargs):
        async with self.lock:
            row = self.rows.get(query["eventId"])
            if row is None or row["reserved"] >= query["reserved"]["$lt"]:
                return None
            row["reserved"] += update["$inc"]["reserved"]
            return row.copy()

    async def insert_one(self, row):
        async with self.lock:
            if row["eventId"] in self.rows:
                raise DuplicateKey()
            self.rows[row["eventId"]] = row.copy()

    async def update_one(self, query, update):
        async with self.lock:
            self.rows[query["eventId"]]["reserved"] += update["$inc"]["reserved"]


class MemoryRegistrations:
    def __init__(self):
        self.rows = {}
        self.lock = asyncio.Lock()

    async def insert_one(self, row):
        async with self.lock:
            key = (row["studentId"], row["eventId"])
            if key in self.rows:
                raise DuplicateKey()
            oid = ObjectId()
            self.rows[key] = {**row, "_id": oid}
            return SimpleNamespace(inserted_id=oid)


class MemoryOutbox:
    def __init__(self):
        self.rows = {}

    async def update_one(self, query, update, **_kwargs):
        self.rows.setdefault(query["registrationId"], update["$setOnInsert"])


class RegistrationConcurrencyTests(unittest.IsolatedAsyncioTestCase):
    async def run_race(self, students, capacity):
        db = SimpleNamespace(capacity=MemoryCapacity(), registrations=MemoryRegistrations(), outbox=MemoryOutbox())

        async def dependency(request):
            if request.url.path.startswith("/students/"):
                return httpx.Response(200, json={"statut": "ACTIF"})
            return httpx.Response(200, json={"statut": "OUVERT", "capaciteMax": capacity})

        async with httpx.AsyncClient(transport=httpx.MockTransport(dependency)) as client:
            with patch.dict(os.environ, {"JWT_SECRET": SECRET}), patch.object(main, "db", db), patch.object(main, "http", client):
                results = await asyncio.gather(*(
                    main.create_registration(main.RegistrationCreate(studentId=student, eventId=8),
                                             request_for(jwt(subject=str(student))))
                    for student in students
                ), return_exceptions=True)
        return db, results

    async def test_last_place_allows_only_one_confirmation(self):
        db, results = await self.run_race([41, 42], 1)
        self.assertEqual(sum(isinstance(r, main.RegistrationView) for r in results), 1)
        self.assertEqual([r.status_code for r in results if isinstance(r, main.HTTPException)], [409])
        self.assertEqual(db.capacity.rows[8]["reserved"], 1)
        self.assertEqual(len(db.registrations.rows), 1)
        self.assertEqual(len(db.outbox.rows), 1)

    async def test_duplicate_releases_extra_reservation(self):
        db, results = await self.run_race([41, 41], 2)
        self.assertEqual(sum(isinstance(r, main.RegistrationView) for r in results), 1)
        self.assertEqual([r.status_code for r in results if isinstance(r, main.HTTPException)], [409])
        self.assertEqual(db.capacity.rows[8]["reserved"], 1)
        self.assertEqual(len(db.registrations.rows), 1)
        self.assertEqual(len(db.outbox.rows), 1)
