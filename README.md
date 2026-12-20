# ShopFlow — event-driven order processing

[![ci](https://github.com/xylona666/ShopFlow_Java_microserver/actions/workflows/ci.yml/badge.svg)](https://github.com/xylona666/ShopFlow_Java_microserver/actions/workflows/ci.yml)

Three Spring Boot microservices that take an online order, reserve stock, and notify the customer. They talk over **gRPC** (synchronous, when the answer is needed right away) and **Kafka** (asynchronous, when it isn't), and each one owns its own **PostgreSQL** database.

The interesting part is not the happy path but what happens when things fail halfway: a timeout after stock was taken, a crash between saving an order and publishing its event, the same Kafka message delivered twice, two customers buying the last item at once.

## Architecture
```
            POST /orders
 client ───────────────────► order-service ──── gRPC Reserve / Release ────► inventory-service
                               │   (orders DB)        (2 s deadline)            (inventory DB)
                               │                                                SELECT … FOR UPDATE
                               │ same transaction:
                               │   order row + outbox row
                               ▼
                         OutboxRelay ──── Kafka topic "order-events" (key = orderId) ───► notification-service
                                                                                           (notifications DB)
                                                                                           dedupe by eventId
```

| Service | Port | Does |
|---|---|---|
| `order-service` | 8081 (REST) | Accepts orders, calls inventory, writes order + event in one transaction, relays events to Kafka |
| `inventory-service` | 8082 (REST), 9090 (gRPC) | Reserves and releases stock, all-or-nothing per order |
| `notification-service` | 8083 (REST) | Consumes order events, stores one notification per event |
| `contracts` | — | `inventory.proto` (gRPC API) and the `OrderEvent` schema, shared by all services |

## Failure handling — the design decisions
| Problem | What the code does |
|---|---|
| **Overselling** when two orders race for the last unit | `inventory-service` locks product rows with `SELECT … FOR UPDATE`. A test fires 20 concurrent orders at 3 units and checks that exactly 3 succeed. |
| **Deadlocks** between orders that share SKUs | Rows are always locked in SKU order. |
| **Half-reserved orders** (2 of 3 lines in stock) | Reservation is all-or-nothing: the transaction is rolled back if any line fails. |
| **Retries** of Reserve or Release | Both are idempotent, keyed by order id (`reservation` table). |
| **gRPC timeout after inventory committed** | The order is marked `FAILED` and a `Release` is sent; since release is idempotent this is safe whether or not stock was taken. |
| **Lost events** (order saved, crash before Kafka publish) | **Transactional outbox**: the event row is written in the same DB transaction as the order change; `OutboxRelay` publishes it afterwards and marks it sent. |
| **Duplicate events** (crash after publish, before marking sent) | Delivery is at-least-once, so `notification-service` records each `eventId` in `processed_event` in the same transaction as the notification and skips repeats. |
| **Out-of-order events for one order** | Kafka key = order id, so an order's events stay on one partition, in order. |
| **Poison messages** | 3 retries, then the message goes to `order-events.DLT` instead of blocking the partition; unparseable JSON goes there immediately. |
| **No DB transaction held during network calls** | The order is saved (tx 1), inventory is called, then the result is saved (tx 2). |

## API
```bash
# place an order → 201 CONFIRMED · 409 REJECTED (out of stock / unknown SKU) · 503 FAILED (inventory down) · 400 invalid
curl -s localhost:8081/orders -H 'content-type: application/json' \
  -d '{"customerId": "c-42", "lines": [{"sku": "HELMET-M", "quantity": 2}, {"sku": "LIGHT-SET", "quantity": 1}]}'

curl -s localhost:8081/orders/{id}                          # order with line prices and total
curl -s localhost:8082/products                             # current stock
curl -s 'localhost:8083/notifications?customerId=c-42'      # "Order 3f2a9c1e confirmed. Total: $157.00"
```

## Run it
```bash
docker compose up --build      # Postgres, Kafka (KRaft), and the three services
./scripts/smoke.sh             # end-to-end check: order → stock drops → notification arrives → oversized order rejected
mvn verify                     # unit + integration tests (H2, embedded Kafka, in-process gRPC); no Docker needed
```

## Tests
- **inventory-service** — reservation, all-or-nothing rollback, idempotent retry and release, unknown SKUs, a 20-thread overselling test, and the gRPC API over an in-process channel.
- **order-service** — confirmed / rejected / inventory-down paths, the outbox contents, REST status codes and validation, and the relay publishing to an embedded Kafka broker with the order id as key.
- **notification-service** — the same event delivered twice produces one notification; a malformed message goes to the DLT without blocking the next one.
- **CI** runs `mvn verify`, then starts the whole stack with Docker Compose and runs the smoke test.

## Tech stack
Java 21 · Spring Boot 3.5 · gRPC / Protocol Buffers · Apache Kafka (KRaft) · PostgreSQL · Spring Data JPA / Hibernate · Flyway · Docker Compose · JUnit 5 · Mockito · Awaitility · GitHub Actions

## What I'd add next
- Run several `order-service` instances: the relay would need `FOR UPDATE SKIP LOCKED` (or leader election) so two relays don't send the same batch.
- Expire reservations for orders that never complete.
- Tracing across gRPC and Kafka with OpenTelemetry.
