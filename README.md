# MS Registration Service

FastAPI service that owns registration data in MongoDB. It checks Student and Event over HTTP, atomically reserves an event capacity slot, rejects active duplicates, supports cancellation without deleting records, and retries `RegistrationConfirmed` from a MongoDB outbox until Kafka accepts it.

## API

- `POST /registrations` — `{ "studentId": 12, "eventId": 4 }`, returns `201` after validation and persistence.
- `GET /registrations/{id}`
- `GET /registrations/student/{studentId}` — students can read only their own records.
- `GET /registrations/event/{eventId}` — administrator only.
- `DELETE /registrations/{id}` — soft cancellation (`CANCELLED`), owner or administrator only.
- `GET /registrations/event/{eventId}/summary` — aggregate counts for Event Service fallback statistics.
- `GET /health`, `GET /metrics`.

Student and Event requests use bounded HTTPX timeouts. Missing records return `404`, a closed/full event or duplicate returns `409`, dependency/Mongo failures return `503`; a dependency outage never confirms a registration. Confirmations use Kafka topic `registration.confirmed`, JSON fields `eventType`, `registrationId`, `studentId`, `eventId`, `confirmedAt`. The outbox is durable and repaired/retried in the background after broker failures.

The service validates the shared HS256 JWT (issuer `campuslife`) itself, and enforces registration ownership. It explicitly registers and heartbeats with Eureka through its REST API when `EUREKA_ENABLED=true`; service name is `MS-REGISTRATION-SERVICE`.

Run `uvicorn app.main:app --reload --port 8000` after installing `requirements.txt`. Settings use environment variables: `MONGO_URL`, `MONGO_DATABASE`, `STUDENT_SERVICE_URL`, `EVENT_SERVICE_URL`, `KAFKA_BOOTSTRAP_SERVERS`, `JWT_SECRET`, and `EUREKA_URL`.
"# Projet_ms_event" 
