import asyncio
import json
import unittest
from datetime import datetime, timezone
from types import SimpleNamespace
from unittest.mock import patch

from app import main


class Cursor:
    def __init__(self, rows):
        self.rows = rows

    def sort(self, *_args):
        return self

    def limit(self, *_args):
        return self

    def __aiter__(self):
        async def iterate():
            for row in self.rows:
                yield row
        return iterate()


class Outbox:
    def __init__(self, published):
        self.published = published
        self.row = {
            "_id": "outbox-1", "registrationId": "registration-1", "publishedAt": None,
            "payload": {"eventType": "RegistrationConfirmed", "registrationId": "registration-1",
                        "studentId": 11, "eventId": 8, "confirmedAt": datetime.now(timezone.utc)},
        }

    def find(self, _query):
        return Cursor([self.row] if self.row["publishedAt"] is None else [])

    async def find_one(self, *_args):
        return self.row

    async def update_one(self, _query, update):
        self.row.update(update["$set"])
        self.published.set()


class OutboxRecoveryTests(unittest.IsolatedAsyncioTestCase):
    async def test_broker_outage_keeps_outbox_until_recovery(self):
        offline = asyncio.Event()
        published = asyncio.Event()
        messages = []
        outbox = Outbox(published)

        class Admin:
            async def command(self, _command):
                return {"ok": 1}

        class Producer:
            async def start(self):
                if not offline.is_set():
                    offline.set()
                    raise OSError("broker unavailable")

            async def stop(self):
                pass

            async def send_and_wait(self, topic, key, value):
                messages.append((topic, key, json.loads(value)))

        db = SimpleNamespace(registrations=SimpleNamespace(find=lambda _: Cursor([])), outbox=outbox)
        with patch.object(main, "db", db), patch.object(main, "mongo", SimpleNamespace(admin=Admin())), \
             patch.object(main, "kafka", None), patch.object(main, "kafka_available", False), \
             patch.object(main, "AIOKafkaProducer", side_effect=lambda **_: Producer()), \
             patch.object(main.logger, "warning"):
            task = asyncio.create_task(main.dispatch_outbox())
            try:
                await asyncio.wait_for(offline.wait(), 3)
                self.assertEqual((await main.health())["kafka"], "DEGRADED")
                self.assertIsNone(outbox.row["publishedAt"])
                self.assertEqual(messages, [])
                await asyncio.wait_for(published.wait(), 6)
                self.assertEqual(len(messages), 1)
                self.assertEqual(messages[0][1], b"registration-1")
                self.assertEqual(messages[0][2]["eventType"], "RegistrationConfirmed")
                self.assertIsNotNone(outbox.row["publishedAt"])
            finally:
                task.cancel()
                try:
                    await task
                except asyncio.CancelledError:
                    pass
