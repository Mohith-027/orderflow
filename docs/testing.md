# Test evidence and coverage

Run `./gradlew test jacocoTestReport` with JDK 21 for the sample suite and its report. The HTML report is at `build/reports/jacoco/test/html/index.html`.

Run `./gradlew clean build coreCoverage` with the disposable PostgreSQL, Redis and Kafka dependencies described in [local setup](local-setup.md) and [events](events.md). The aggregate task runs the sample suite plus `postgresTest`, `redisTest` and `kafkaTest`. The aggregate HTML report is at `build/reports/jacoco/coreCoverage/html/index.html`.

The CI summary shows the percentage and covered lines against the 90% line-coverage target for `QuoteService`, `Reservations`, `Carts`, `Orders`, `Payments` and `Fulfilment`, including their nested types. CI publishes the HTML and XML as the `core-backend-coverage` artifact. The target is tracked as a metric while coverage is established.

The browser suite exercises the real HTTP application and disposable services separately. Payment outcomes and notification delivery are simulated. Browser and frontend test execution do not contribute to the Java coverage figure.
