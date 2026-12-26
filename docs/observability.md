# Request diagnostics

API responses include an `X-Correlation-Id` header, including validation and security errors. An upstream client can supply a UUID in the same header. OrderFlow creates a UUID when the header is absent or invalid. The ID is for diagnostics only.

Start the application in either profile and run:

```sh
curl -i -H 'Content-Type: application/json' \
  -H 'X-Correlation-Id: 2b359ad9-c0e2-4da6-9c59-13e88c2061a1' \
  -d '{"items":[{"sku":"PEN-01","quantity":1}]}' \
  http://127.0.0.1:8080/api/v1/quotes
```

Search the application logs for the response ID. The completion line records the HTTP method, matched Spring route template, status and elapsed milliseconds. Unmatched requests use the label `unmatched`. The completion line omits raw URLs, query strings, request bodies and credentials. Kafka and scheduled tasks have their own execution context. Trace propagation into these tasks is tracked in the [roadmap](roadmap.md).

## Local metrics and load

The opt-in metrics Compose overlay scrapes the API with Prometheus and provisions a Grafana dashboard. The storefront and gateway serve only the usual API and health routes. The API's Prometheus endpoint stays on the internal Compose network. Grafana and Prometheus bind to loopback.

From the repository root, set the database password as documented in the [container guide](containers.md) and run:

```sh
docker compose -f compose.yaml -f compose.app.yaml -f compose.metrics.yaml \
  --profile cache --profile events up -d --build --wait
docker compose -f compose.yaml -f compose.app.yaml -f compose.metrics.yaml \
  --profile cache --profile events run --rm -T k6 run /scripts/catalogue.js
```

Open [Grafana](http://127.0.0.1:3000/d/orderflow/orderflow-service-metrics) for request rates by status and p95 quote and order operation latency. Operation labels contain method names and success or error outcomes. Request arguments and user identifiers are excluded from these metrics and operation logs. Checkout error handling and HTTP statuses continue through the existing API handlers.

The k6 probe uses five clients over a 20-second interval against the seeded catalogue. It checks current seed prices, successful responses and p95 below 1 second. This is a reproducible smoke threshold for the local stack. The PostgreSQL quote test counts prepared statements for a two-product quote and expects one lookup. The catalogue benchmark below checks the SQL plan separately from the HTTP load probe.

Stop the stack with the same Compose files and profiles followed by `down`.

### Checkout traces

The metrics overlay also runs [Jaeger](http://127.0.0.1:16686) for local traces. Use the `orderflow` service filter to inspect a checkout trace. OpenTelemetry exports via local OTLP. The order event stores the W3C trace parent with the transaction. The relay uses it when publishing to Kafka, and the notification consumer restores the parent from the Kafka header. Older events without a trace parent still publish and consume. The trace header carries identifiers only.

The default application profile keeps telemetry export disabled. In the metrics profile every request is sampled for this synthetic demo. CI supplies a known trace ID to the browser's first checkout request and verifies that the same trace reaches the publisher and consumer.

### Catalogue query plans

Run `psql "$ORDERFLOW_EXPLAIN_DB" -v ON_ERROR_STOP=1 -f ops/postgres/explain-catalogue.sql` against a disposable migrated database. The script adds 50,001 synthetic products in a transaction and rolls the inserts back after comparing both query plans. It flushes the GIN pending lists to measure a settled catalogue. A large recent import can produce different plans until index maintenance runs. A selective substring containing trigrams can use the GIN expression indexes on the lower-cased product name and SKU. Inspect the actual scan, buffer counts and execution time before changing indexes. PostgreSQL can still choose a sequential scan for short terms or small tables.

The catalogue migration requires PostgreSQL's [pg_trgm extension](https://www.postgresql.org/docs/17/pgtrgm.html). The database role running Flyway needs permission to install the extension, or the extension can be installed ahead of migration.
