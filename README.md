# PayFlow API

An event-driven payment processing API inspired by Brazil's Pix instant payments,
built with **Java 21, Spring Boot 3, PostgreSQL and Apache Kafka**.

> **About this project:** PayFlow is a portfolio project by
> [Matheus Cordeiro](https://github.com/mathzeggio), a senior software engineer
> with 5+ years building banking and financial systems. It distills the patterns
> that matter most in real payment systems — idempotency, transactional outbox,
> guarded state machines and at-least-once event delivery — into a small,
> runnable codebase. It is not a production payment processor: settlement is
> simulated and there is no auth yet (see [Roadmap](#roadmap)).

[![CI](https://github.com/mathzeggio/payflow-api/actions/workflows/ci.yml/badge.svg)](https://github.com/mathzeggio/payflow-api/actions/workflows/ci.yml)

## Why these patterns?

Payment APIs fail in specific, expensive ways: a client retries after a timeout
and the customer is charged twice; the database commits but the event to Kafka
is lost; a consumer processes the same message twice and settles twice.
PayFlow is built around preventing exactly those failures:

- **Idempotent creation** — every `POST /payments` requires an
  `Idempotency-Key`. Same key + same payload returns the original payment;
  same key + different payload returns `409`. A unique database constraint is
  the final guard against concurrent duplicate requests.
- **Transactional outbox** — the payment row and its `PaymentCreated` event are
  written in the *same* database transaction. A relay publishes outbox rows to
  Kafka afterwards, so events are never lost and never published for a
  transaction that rolled back (the dual-write problem).
- **Guarded state machine** — `CREATED → PROCESSING → COMPLETED | FAILED`,
  with illegal transitions rejected in the domain. This is what makes
  duplicate Kafka deliveries harmless.
- **Money in minor units** — amounts are stored as integer centavos/cents.
  The API accepts decimals with at most 2 places and rejects anything it would
  have to round.

## Architecture

```mermaid
flowchart LR
    Client -->|POST /api/v1/payments<br/>Idempotency-Key| API[PayFlow API]
    API -->|1 tx: payment + outbox event| DB[(PostgreSQL)]
    Relay[Outbox Relay] -->|poll unpublished| DB
    Relay -->|publish, key = paymentId| Kafka[(Kafka<br/>payflow.payments.events)]
    Kafka --> Consumer[Settlement Consumer]
    Consumer -->|CREATED → PROCESSING → COMPLETED/FAILED<br/>+ outbox event, 1 tx| DB
    Kafka -.-> Downstream[Downstream consumers<br/>notifications · ledger · reconciliation]
```

The settlement consumer reads the same topic it ultimately publishes
`PaymentCompleted`/`PaymentFailed` to, ignoring everything except
`PaymentCreated` — downstream systems consume the outcome events.

## Key design decisions & trade-offs

**Idempotency, with payload fingerprinting.** Storing only the key is not
enough: if a client reuses a key for a *different* payment, silently returning
the first payment hides a bug and can lose money. PayFlow stores a SHA-256
fingerprint of the canonical request and returns `409` on mismatch — the same
approach Stripe documents for its idempotency keys. The check-then-insert race
is closed by the unique constraint: the losing request re-reads the winner's
row and treats it as a replay.

**Outbox over dual writes (and over Kafka transactions).** Publishing to Kafka
inside the request transaction doesn't work — Kafka can't join the database
transaction. The outbox makes the database the source of truth and the relay
an at-least-once publisher. The trade-off is polling latency (~1s here) and
duplicate events after a crash between Kafka ack and marking the row
published. Change-data-capture (Debezium) would remove the polling; it's on
the roadmap.

**"Exactly-once" is a composition, not a feature.** End-to-end exactly-once
delivery doesn't exist across a database and a broker. What PayFlow does
instead: idempotent Kafka producer (`enable.idempotence=true`, `acks=all`),
at-least-once relay, and an idempotent consumer guarded by the state machine.
Together they give *effectively-once processing*, which is what actually
matters for money movement.

**Ordering where it matters.** Events are keyed by `paymentId`, so all events
for one payment land in the same partition and stay ordered, while different
payments process in parallel across 3 partitions.

**Errors as Problem Details (RFC 9457).** Every error has the same shape
(`type`, `title`, `status`, `detail`, `instance`), plus field-level `errors`
for validation failures — clients can branch on `type` instead of parsing
messages.

**Correlation IDs.** `X-Correlation-Id` is accepted or generated per request,
echoed in the response and stamped on every log line via MDC.

## Running it

Prerequisites: Docker + Docker Compose.

```bash
docker compose up --build
```

This starts PostgreSQL, a single-node Kafka (KRaft, no ZooKeeper) and the API.
Flyway applies the schema on boot. Then:

- API: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health
- Prometheus metrics: http://localhost:8080/actuator/prometheus

### Create a payment

```bash
curl -i -X POST http://localhost:8080/api/v1/payments \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 9f1c2a3b-0000-4000-8000-000000000001' \
  -d '{
        "payerId": "payer-123",
        "payeeId": "payee-456",
        "amount": 150.75,
        "currency": "BRL",
        "description": "Invoice #42"
      }'
# 201 Created, status CREATED — settlement completes it asynchronously.
```

Retry the exact same request: you get `200` with `Idempotency-Replayed: true`
and the *same* payment — no double charge. Change the amount but keep the key:
`409 Conflict`.

### Check status / list

```bash
curl http://localhost:8080/api/v1/payments/{id}
curl 'http://localhost:8080/api/v1/payments?status=COMPLETED&page=0&size=20'
```

### See the failure path

Use a payee id containing `invalid` (e.g. `"payeeId": "invalid-key@pix"`) to
simulate an unregistered Pix key — the payment ends `FAILED` with
`failureReason: PAYEE_KEY_NOT_FOUND`.

### Watch the events

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 \
  --topic payflow.payments.events --from-beginning
```

## API summary

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/payments` | Create payment (requires `Idempotency-Key`) |
| `GET` | `/api/v1/payments/{id}` | Get payment by id |
| `GET` | `/api/v1/payments?status=&page=&size=` | List payments, filter by status |

Supported currencies: `BRL`, `USD`. Amounts: decimal, max 2 places, min `0.01`.

## Testing

```bash
mvn verify
```

- **Unit tests** — state machine transitions, money conversion/rounding rules,
  idempotency replay/conflict logic, settlement idempotency under duplicate
  delivery (JUnit 5 + Mockito).
- **API integration tests** — full HTTP flow against a real database with
  Flyway migrations: create → replay → conflict → fetch → list, validation and
  Problem Details shapes.
- **PostgreSQL migration test (Testcontainers)** — verifies migrations and JPA
  mappings against real PostgreSQL 16. Runs in CI; skips automatically on
  machines without Docker.

## Tech stack

Java 21 · Spring Boot 3.4 (Web, Data JPA, Validation, Actuator) ·
Spring Kafka · PostgreSQL 16 · Flyway · springdoc-openapi ·
JUnit 5 · Mockito · Testcontainers · Docker Compose · GitHub Actions

## Roadmap

- [ ] Authentication & authorization (OAuth2 / JWT, per-client idempotency scope)
- [ ] Rate limiting and abuse protection
- [ ] Dead-letter topic + retry policy for poison messages
- [ ] Debezium CDC relay instead of polling
- [ ] Reconciliation job (outbox vs. Kafka vs. settlement outcomes)
- [ ] OpenTelemetry tracing across API → Kafka → consumer
- [ ] Refunds and partial captures (state machine extension)
- [ ] Multi-instance relay with `FOR UPDATE SKIP LOCKED`

## License

[MIT](LICENSE) © Matheus Cordeiro
