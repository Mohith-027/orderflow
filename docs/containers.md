# Run OrderFlow in Docker

Use Docker with Compose v2. The full stack builds Java 21 API and gateway images and a production React image. Nginx serves the storefront and forwards same-origin requests to [Spring Cloud Gateway](gateway.md). PostgreSQL persists to a named volume. Redis caches carts, and Kafka carries asynchronous order events. The API and gateway containers use private Compose endpoints.

Run these commands from the repository root in a shell with OpenSSL. Keep the generated local database password for the lifetime of the volume.

```sh
export ORDERFLOW_DB_PASSWORD="$(openssl rand -hex 24)"
docker compose -f compose.yaml -f compose.app.yaml --profile cache --profile events up -d --build --wait
curl --fail --retry 30 --retry-delay 2 --retry-all-errors http://localhost:8080/actuator/health
```

Open [the storefront](http://localhost:8080) and register a synthetic customer. Browse products, add a pen to the cart and use the simulated payment controls at checkout. Set `ORDERFLOW_WEB_PORT` before startup to change the storefront port. The development dependency ports also bind to loopback and must be available.

## Diagnose startup or delivery failures

| Symptom | Check and recovery |
| --- | --- |
| Health returns 502 during startup | Inspect `docker compose -f compose.yaml -f compose.app.yaml logs api` for database connectivity or migration errors. Health is ready when it reports `UP`. |
| PostgreSQL rejects the password | Restore the original password for the named volume. PostgreSQL only uses the initialization password when it creates a database directory. |
| Login is rejected after an API restart | Sign out and sign in again. The demo API generates its signing key in memory on each startup. |
| Notifications are delayed | Inspect Kafka and API logs. The host client uses 9092. The container API uses the Kafka listener on 29092. See the [outbox recovery procedure](events.md). |

Stop the stack with `docker compose -f compose.yaml -f compose.app.yaml --profile cache --profile events down`. The named volume retains your data across restarts.

The container configuration is for a local, single-instance demo. Payments and notification delivery use local simulations. The browser smoke script can target the running stack with `ORDERFLOW_SMOKE_ORIGIN=http://127.0.0.1:8080`. It requires Chrome or Chromium, the storefront test dependencies and a freshly seeded database. The CI job provisions a synthetic operator for fulfilment and return tests.
