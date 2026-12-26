# OrderFlow development roadmap

OrderFlow starts as a Spring Boot application organised by feature. The full-stack target is **30 December 2026**. AI integration and final acceptance are targeted for **4 January 2027**. Each completed feature needs working code, repeatable tests and an example or a documented way to verify it.

## Foundation and storefront · 25–26 December

- [x] Bootstrap Java 21 and Spring Boot with Gradle, a health check and automated tests.
- [x] Calculate an INR quote using server-side prices. Reject duplicate SKUs and invalid inputs.
- [x] Add PostgreSQL, Flyway and a sample mode. Verify fresh migration and a repeat startup.
- [x] Load prices with Spring Data JPA in one query. Check price and SKU constraints and exercise the quote contract against both catalogues.
- [x] Register users with validation, unique emails and password hashing. Return safe account fields.
- [x] Add Spring Security, JWT, OAuth2 resource server and role-based access. Verify anonymous, forbidden and successful requests, including cross-account access.
- [x] Manage customer profiles, addresses and preferences. Provide consistent API validation and problem responses.
- [x] Implement categories, product search, filters, sorting, pagination and admin updates with optimistic locking.
- [x] Include [Spring Batch product import](accounts.md#import-new-products).
- [x] Start the React, TypeScript and Tailwind storefront with sign-in, product browsing, search and item details.

## Checkout · 27–28 December

- [x] [Reserve inventory transactionally](inventory.md). Compare locking approaches and atomic updates. Prove that concurrent requests cannot oversell the last unit.
- [x] Add the [customer cart API](accounts.md#customer-cart), expiry and transactional price checks.
- [x] Add Redis caching to the cart. Exercise distributed locking and stale-cache recovery.
- [x] [Place an order once per idempotency key](checkout.md). Snapshot prices, enforce ownership and verify retries.
- [x] Implement simulated payment success, timeout, rejection and refunds. Handle duplicate callbacks.
- [x] Coordinate the local transactional checkout saga. Release inventory or compensate payments on failure. Schedule expiry of abandoned reservations and orders.
- [x] Connect the customer cart screen and verify persistence through sign-out and sign-in.
- [x] Connect address selection, checkout, payment status and order history screens to the APIs.

## Fulfilment and full-stack acceptance · 29–30 December

- [x] Publish [order events via a transactional outbox](events.md). Exercise Kafka consumers, deduplication, retries and dead-letter handling.
- [x] [Track shipments, cancellation, delivery, returns and refunds. Enforce valid transitions and record an audit trail.](fulfilment.md)
- [x] Add [asynchronous order notifications with local test delivery](events.md). Provide customer tracking and operator controls.
- [x] Complete the [React admin dashboard](fulfilment.md) for products, inventory, orders and fulfilment. Test empty, error and unauthorised states.
- [x] Integrate [Spring Cloud Gateway](gateway.md) routing, JWT authentication, Redis-backed authentication rate limits and Resilience4j circuit breakers. Document service boundaries and test inter-service failures.
- [x] Correlate HTTP API requests and errors with request IDs and completion logs. See [request diagnostics](observability.md).
- [x] Add [AOP operation timing, Actuator, Prometheus and Grafana with a k6 catalogue and quote load probe](observability.md#local-metrics-and-load). Guard against per-SKU SQL lookups in quote calculation.
- [x] Propagate [OpenTelemetry trace context](observability.md#checkout-traces) from HTTP requests across the outbox and Kafka delivery.
- [x] Verify [catalogue search indexes against a 50,001-product synthetic fixture](observability.md#catalogue-query-plans).
- [x] Publish [core Java line coverage in CI](testing.md) and track the 90% goal.
- [x] Extend [JUnit, Mockito, Testcontainers and Cucumber coverage](testing.md#payment-recovery-scenarios).
- [x] Configure the [local SonarQube quality gate](testing.md#local-sonarqube-quality-gate).
- [x] [Run the SonarQube quality gate](release-verification.md#test-evidence) on a disposable runner and record the result.
- [x] Supply [full-stack Docker setup and local startup recovery instructions](containers.md).
- [x] Supply opt-in [OpenAPI/Swagger, architecture and recovery docs](architecture.md) and a [deployment guide for EC2, RDS and S3](aws-deployment.md) with local verification and live deployment status.
- [x] Verify the clean browser journey with AI disabled, including customer checkout, operator dispatch, customer tracking, rejected payments, retries after a lost response and refunds.

## Spring AI · 31 December–3 January

- [x] Offer [natural-language shopping recommendations](assistant.md) grounded in available products and current prices.
- [x] [Explain delays and order status](assistant.md#order-explanations) using the signed-in customer's actual order events.
- [x] [Summarise sales and inventory](assistant.md#operator-sales-and-stock-summaries) from authorised, deterministic admin reports.
- [x] [Answer support questions](assistant.md#cited-policy-support) using pgvector, source citations and abstention.
- [x] Connect all four capabilities to the UI and exercise role boundaries, missing evidence and provider outages with stubs.
- [x] [Verify the live local provider](release-verification.md#test-evidence) and repeat the [browser checkout journeys with AI enabled, unavailable and disabled](assistant.md#browser-acceptance-with-local-models).

## Final acceptance · 4 January

- [x] [Repeat the clean install, customer and operator journeys and failure recovery](release-verification.md#test-evidence). Record real-provider and stubbed results.
- [x] Fix regressions and record the [demo, test evidence and release notes](release-verification.md).
