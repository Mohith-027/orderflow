# OrderFlow development roadmap

Start with one Spring Boot application organised by feature. Each step should leave a working API, a reproducible test, and an example for any new endpoint. Extract a service only when a clear boundary and a failure scenario justify it.

## Foundation

- [x] Bootstrap Java 21 and Spring Boot with Gradle, a health check and automated tests.
- [x] Calculate an INR quote using server-side prices. Reject duplicate SKUs and invalid inputs.
- [ ] Add an opt-in local PostgreSQL profile and a Flyway migration for the catalogue. Test a clean database and a repeat startup. Preserve the quick-start experience.
- [ ] Implement a database-backed price catalogue. Check price and SKU constraints and run the quote contract against both adapters.
- [ ] Introduce account registration with validation, unique emails and password hashing. Return only safe account fields.
- [ ] Secure customer and admin operations with Spring Security. Test anonymous, forbidden and successful requests.
- [ ] Add product search and admin updates with pagination and optimistic locking.

## Order lifecycle

1. Reserve stock transactionally and prove that concurrent requests cannot oversell the last unit.
2. Add a customer cart, expiration rules and a checkout price check. Evaluate Redis for short-lived state.
3. Place an order once per idempotency key. Snapshot unit prices and verify retries and ownership.
4. Simulate payment success, timeout and rejection. Release inventory on failure and test duplicate callbacks.
5. Publish order events with an outbox. Add Kafka consumers with deduplication, retries and dead-letter handling.
6. Track dispatch, delivery, cancellation and refunds. Test valid transitions and record an audit trail.

## Full-stack milestones

- Measure slow queries and concurrency under repeatable load. Add indexes and observability based on measurements.
- Build a React and TypeScript dashboard for customers and operators. Exercise the quote-to-delivery flow end to end.
- Add an optional read-only Spring AI summary of order events. A provider outage must leave core operations available.
- Document local deployment, operational checks and recovery. Use only synthetic data and simulated payments.
