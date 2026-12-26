# OrderFlow architecture and recovery

```mermaid
flowchart TD
    Browser["React storefront"] --> Proxy["Same-origin HTTP proxy"]
    Proxy --> Gateway["Spring Cloud Gateway"]
    Gateway --> API["Spring Boot API"]
    API --> Database["PostgreSQL"]
    API --> Cache["Optional Redis cart cache"]
    Database --> Relay["Outbox relay in the API process"]
    Relay --> Kafka["Kafka"]
    Kafka --> Consumer["Notification consumer in the API process"]
    Consumer --> Database
```

Accounts authenticate bearer tokens and resolve the current role. Catalogue reads and checkout use server-owned prices in integer paise. Cart and inventory changes are written to PostgreSQL. The Redis snapshot cache is optional. Order creation reserves inventory and records an idempotency key. Simulated payment resolution and fulfilment transitions update the order, its audit history and the transactional outbox.

The application modules run in one API JVM. The separate [Spring Cloud Gateway](gateway.md) provides the HTTP edge. PostgreSQL is the system of record. Kafka separates asynchronous notification delivery from the request transaction, and the consumer deduplicates events in PostgreSQL. The browser uses a single origin. See the [checkout contract](checkout.md), [fulfilment transitions](fulfilment.md) and [outbox contract](events.md).

| Failure | Recovery |
| --- | --- |
| Browser loses the order creation response | Retry with the same idempotency key and original request to recover the saved order. |
| Simulated payment times out | Resolve the pending payment through its completion endpoint. Expiry releases abandoned inventory. |
| Redis is unavailable | Continue using PostgreSQL cart snapshots. Inspect the bounded cache leases and stale-cache behaviour in the [cart guide](accounts.md#customer-cart). |
| Kafka is unavailable or delivery is delayed | Preserve the outbox. Inspect dead events and use the operator retry after fixing the broker or consumer. |
| API restarts | Sign in again to obtain a token from the new in-memory signing key. Verify health before resuming traffic. |
| Migration fails | Stop the rollout and inspect Flyway and database logs. Restore a verified backup into an isolated database if recovery is needed. Avoid rolling back the application against an incompatible schema. |

## API reference

Enable the opt-in `api-docs` profile alongside `postgres` for the full API. The sample profile exposes only its quote operation in the specification.

```sh
./gradlew bootRun --args='--spring.profiles.active=postgres,api-docs'
```

Open [Swagger UI](http://localhost:8080/swagger-ui/index.html) or inspect the [OpenAPI JSON](http://localhost:8080/v3/api-docs). Call `POST /api/v1/auth/login`, then enter the returned access token under **Authorize** in Swagger UI for protected operations. The API still enforces the required role and resource ownership. Use only synthetic credentials. The Docker storefront proxies the application API and health endpoint. Run the API directly on loopback to inspect Swagger UI.
