# Transactional events and local notifications

Order transactions commit their authoritative state and append-only events in PostgreSQL. Flyway V11 backfills an outbox row for every previous event and installs an AFTER INSERT trigger; rolling back an event also rolls back its outbox entry. No Kafka call is made in checkout.

With ORDERFLOW_EVENTS_ENABLED=true (default false), Spring Kafka publishes the order UUID as key and the event ID as value to orderflow.order-events.v1, with three partitions. No account IDs, addresses, prices, or credentials are sent. Relay claims use FOR UPDATE SKIP LOCKED, one transaction per send. Pending earlier events of an order block a later one; dead events no longer block it. The relay marks PUBLISHED only after a broker acknowledgement. A crash between acknowledgement and commit may duplicate a message, so the transport is **at least once**, not exactly once. Replaying a dead event can deliver it after newer events; the database event ID is the authoritative history ordering.

The relay uses a bounded send and exponential retry delay (2, 4, 8, 16 seconds before the fifth attempt); after five failures it marks DEAD. Operators can list failures at GET /api/v1/admin/outbox/dead and replay at PUT /api/v1/admin/outbox/{eventId}/retry after fixing the broker. Replay never changes order state. Error metadata contains only the exception class.

The notification consumer uses the event reference to resolve the owner and current order-update preference from the database. The receipt and local delivery record commit in one transaction before the Kafka offset is acknowledged. Duplicate receipts do not deliver again, including after opt-out. A transient consumer exception gets two retries; exhausted or malformed messages are sent to orderflow.order-events.v1.DLT, preserving partition and key. DLT publishing failures are not acknowledged as successful recovery. Review dead records using a local broker console, fix the cause, then republish a valid reference to the original topic if genuinely needed. The local notification feed is owner-scoped at GET /api/v1/me/notifications and in the customer UI. It does not send email, SMS or carrier messages.

## Reproduce locally

Use a disposable database and broker for testing; do not run test tasks against application data.

- Start PostgreSQL, Redis and Kafka: `docker compose --profile cache --profile events up -d --wait`.
- Create a disposable test database and set ORDERFLOW_TEST_DB_URL as in the README.
- Run `./gradlew clean build postgresTest redisTest kafkaTest`. The PostgreSQL tests use a synthetic sender failure to exercise retry/dead/replay and check transactional rollback, deduplication and opt-out. KafkaEventTests uses a real broker, a deterministic transient database failure, a duplicate delivery and a poison message routed to the DLT.
- Use a separate fresh broker for browser smoke and the application database (event IDs and consumer offsets are local to one environment). Set ORDERFLOW_EVENTS_ENABLED=true and the optional ORDERFLOW_KAFKA_BOOTSTRAP (defaults to 127.0.0.1:9092). Run the application as documented; submit a synthetic order and refresh Notifications. CI starts a separate disposable broker before the browser suite.
- With events disabled checkout, payment and fulfilment remain functional; the outbox retains pending events until enabled.

The broker is a loopback-only, single-node KRaft demonstration, not a production topology. Provision the two topics with appropriate partitions, replication and ACLs before enabling in a multi-node environment. The notification store is test delivery only. Set retention and monitor outbox lag, dead rows and DLT in production; no external deployment is performed here.
