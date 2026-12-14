# Permit Renewal Service

[![CI](https://github.com/MuazSufiAwasi/permit-renewal-service/actions/workflows/ci.yml/badge.svg)](https://github.com/MuazSufiAwasi/permit-renewal-service/actions/workflows/ci.yml)

A permit-renewal workflow where approval depends on several independent checks answered over Kafka. A renewal stays **pending** until every required check has replied, is approved or rejected from the combined result, and is routed to **manual review** if any check does not answer in time.

## The problem this solves

In a request-reply system built on events it is easy to approve too early: the renewal handler sees one or two positive replies and completes the application before the remaining checks have answered. Duplicate replies, replies that arrive after a decision, and two workers answering the same check make it worse. This service makes the pending state explicit. Each renewal records which checks it is waiting for, every inbound event is applied at most once, state changes happen under a row lock, and a scheduler moves anything that waited too long to manual review instead of leaving it stuck or silently approved.

## Stack

| Layer | Choice |
|---|---|
| Runtime | Java 21, Spring Boot 4.2 |
| Messaging | Apache Kafka 4.3 (KRaft, single broker) via Spring Kafka |
| Storage | PostgreSQL 17, Flyway migrations, Spring Data JPA |
| Tests | JUnit 5, Testcontainers (Kafka and PostgreSQL), 25 tests |
| Packaging | Multi-stage Dockerfile, Docker Compose, GitHub Actions |

## Run it

```bash
SPRING_PROFILES_ACTIVE=simulator docker compose up -d --build
curl http://localhost:8080/actuator/health
```

With the `simulator` profile the service answers its own check requests, so a submitted renewal is decided within seconds. Without the profile, replies have to come from a real worker or by hand (see below).

Kafka is reachable from the host on `localhost:9092` and PostgreSQL on `localhost:5432` (user, password and database are all `renewals`). The application container uses the internal listeners.

Build and test without Docker Compose (needs JDK 21 and a Docker daemon for Testcontainers):

```bash
./mvnw verify
```

### Try the three outcomes

```bash
post() { curl -s -X POST http://localhost:8080/renewals -H 'Content-Type: application/json' \
  -d "{\"permitNo\":\"$1\",\"holderId\":\"H-7\",\"permitClass\":\"B2\",\"requestedYears\":3}"; }

post P-1001            # approved once the three simulated checks pass
post P-1002.FAIL       # rejected: the suffix makes every simulated check fail
post P-1003.SILENT     # manual review after the timeout: the suffix makes the simulator stay silent
```

Read a renewal back with `GET /renewals/{id}`. The default timeout is two minutes; shorten it to see the silent case quickly:

```bash
CHECK_TIMEOUT=PT20S TIMEOUT_SCAN_EVERY=PT5S SPRING_PROFILES_ACTIVE=simulator docker compose up -d
```

## How it works

```mermaid
sequenceDiagram
    participant C as Client
    participant S as Renewal service
    participant DB as PostgreSQL
    participant K as Kafka
    participant W as Check workers

    C->>S: POST /renewals
    S->>DB: renewal PENDING + one renewal_check row per required check
    S-->>C: 201 Created
    S->>K: renewal.check.requested (one event per check, after commit)
    K->>W: CheckRequested
    W->>K: renewal.check.completed (PASS / FAIL)
    K->>S: CheckCompleted
    S->>DB: processed_event + lock renewal + record result
    S->>DB: completion rule: APPROVED / REJECTED / still PENDING
    Note over S,DB: scheduler: PENDING past deadline -> MANUAL_REVIEW
    C->>S: POST /renewals/{id}/decision (manual review only)
```

```mermaid
stateDiagram-v2
    [*] --> PENDING: submit
    PENDING --> APPROVED: every check PASS
    PENDING --> REJECTED: any check FAIL
    PENDING --> MANUAL_REVIEW: deadline passed
    MANUAL_REVIEW --> APPROVED: person decides
    MANUAL_REVIEW --> REJECTED: person decides
    APPROVED --> [*]
    REJECTED --> [*]
```

## API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/renewals` | Submit a renewal. Returns `201` with the renewal and its pending checks, and a `Location` header. `400` on validation failure. |
| `GET` | `/renewals/{id}` | Read a renewal with the state of each check. `404` if unknown. |
| `POST` | `/renewals/{id}/decision` | A person closes a renewal that is in `MANUAL_REVIEW` with `APPROVED` or `REJECTED`. `409` in any other state, `400` for any other outcome. |

```bash
curl -s -X POST http://localhost:8080/renewals -H 'Content-Type: application/json' \
  -d '{"permitNo":"P-2001","holderId":"H-7","permitClass":"B2","requestedYears":3}'

curl -s -X POST http://localhost:8080/renewals/<renewal-id>/decision -H 'Content-Type: application/json' \
  -d '{"outcome":"APPROVED","reason":"Verified with the issuing office","decidedBy":"officer-17"}'
```

## Events

On submit, one `CheckRequested` per required check is published to `renewal.check.requested`, keyed by renewal id, after the database transaction commits:

```json
{"eventId":"...","renewalId":"...","checkType":"STATUS","permitNo":"P-2001","holderId":"H-7","requestedAt":"..."}
```

Check workers answer on `renewal.check.completed`, keyed by renewal id so replies for one renewal stay in order. `eventId` must be unique per reply; `result` is `PASS` or `FAIL`:

```json
{"eventId":"...","renewalId":"...","checkType":"STATUS","result":"PASS","detail":"permit active","completedAt":"..."}
```

To answer a renewal by hand while the stack is up without the simulator:

```bash
docker exec -i prs-kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:19092 \
  --topic renewal.check.completed --property parse.key=true --property key.separator='|' <<'EOF'
<renewal-id>|{"eventId":"<uuid>","renewalId":"<renewal-id>","checkType":"STATUS","result":"PASS","detail":"permit active","completedAt":"2026-01-01T00:00:00Z"}
EOF
```

### How a reply is applied

1. If `eventId` is already in `processed_event`, the reply is a redelivery and is ignored.
2. The event id is recorded and the renewal row is locked, so replies for the same renewal apply one at a time.
3. The reply is written to the matching `renewal_check` row. A check that already has a result keeps it: a second worker answering the same check cannot overwrite the first.
4. The completion rule runs over all the renewal's checks: any `FAIL` rejects at once; `APPROVED` needs every check answered `PASS`; otherwise the renewal stays `PENDING`. A reply that lands after the renewal is already decided is recorded on its check row but does not change the decision.

Unreadable messages and events missing required fields are logged and skipped, not retried, so one bad message cannot block the partition.

### Timeout and manual review

Every renewal gets a deadline on submit (`CHECK_TIMEOUT`, default two minutes). A scheduler scans for pending renewals past their deadline (`TIMEOUT_SCAN_EVERY`, default every fifteen seconds), locks each one and, if it is still pending, moves it to `MANUAL_REVIEW` with the names of the checks that never answered. Replies that arrive later are still recorded on their check rows, so the reviewer sees them, but the decision is now a person's. A manual decision is accepted once. `decidedAt` and `decidedBy` then record the person and the time; while in `MANUAL_REVIEW` they record the escalation.

### Check simulator

The `simulator` profile runs a stand-in for the check workers inside the service. It consumes `renewal.check.requested` under its own consumer group and answers each check after a random delay. Settings, all under `renewal.simulator` with environment variable overrides:

| Setting | Variable | Default |
|---|---|---|
| Delay range | `SIM_MIN_DELAY`, `SIM_MAX_DELAY` | 0.5 s to 5 s |
| Probability that a check fails | `SIM_FAIL_PROBABILITY` | 0.1 |
| Probability that a check never answers | `SIM_SILENT_PROBABILITY` | 0.1 |

A permit number ending in `.FAIL` fails every check and one ending in `.SILENT` is never answered, whatever the probabilities, so demos and tests are deterministic.

## Schema

| Table | Purpose |
|---|---|
| `renewal` | One row per application: permit, holder, status, deadline, decision, optimistic-lock version |
| `renewal_check` | One row per required check, keyed by renewal and check type; `result` is null until answered |
| `processed_event` | Idempotency ledger of inbound event ids, written in the same transaction as the state change |

Two database rules back the design: a pending renewal cannot carry a decision timestamp, and a check row is answered if and only if it has a result. A partial index on pending rows keeps the timeout scan cheap.

## Design notes

**Idempotency.** Kafka delivers at least once, and the consumer acknowledges a record only after the service transaction commits. A crash between commit and acknowledgement redelivers the event; the ledger row written in that same transaction makes the second delivery a no-op. The ledger is keyed on the producer's event id, so a worker that retries its own send is also harmless.

**Ordering.** Both topics are keyed by renewal id, so everything about one renewal lands on one partition and arrives in order. The service does not depend on that order for correctness, only for predictability: every state change is decided from the database under a row lock on the renewal, so two replies for the same renewal on different instances are still applied one after the other.

**Why the row lock, not optimistic locking alone.** The completion rule reads all of a renewal's checks and then writes the renewal. Without the lock, two replies arriving together could each see the other's check as unanswered and neither would approve. The `version` column remains as a safety net for any path that bypasses the service.

**Timeout as a decision, not a cleanup.** Escalation to `MANUAL_REVIEW` goes through the same `decide` method as approval and rejection, records who (the system) and why (the checks that never answered), and stamps the time. The scheduler only reads ids; each escalation re-checks the state under the lock, so the scan can run on every instance.

**What is left out on purpose.** Check requests are published after the renewal commits rather than through an outbox table; if the broker is down at that moment the renewal times out into manual review, which is the documented safety net. An outbox is the natural next step. There is also no authentication on the decision endpoint; `decidedBy` is taken from the request body.

## Project layout

```
src/main/java/dev/muazsufi/renewal
  api/          REST controller and request bodies
  application/  RenewalService, CompletionRule, TimeoutScheduler, read model
  domain/       JPA entities, repositories, status enums
  messaging/    event records, outbound publisher, inbound consumer
  simulator/    the check simulator (profile "simulator")
  config/       typed properties, clock, topics
src/main/resources/db/migration   Flyway migrations
src/test/java                     unit tests and Testcontainers integration tests
```

## Licence

MIT. All permit holders, identifiers and check results in this repository are invented.
