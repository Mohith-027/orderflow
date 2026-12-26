# Test evidence and coverage

Run `./gradlew test jacocoTestReport` with JDK 21 for the sample suite and its report. The HTML report is at `build/reports/jacoco/test/html/index.html`.

Run `./gradlew clean build coreCoverage` with the disposable PostgreSQL, Redis and Kafka dependencies described in [local setup](local-setup.md) and [events](events.md). The aggregate task runs the sample suite plus `postgresTest`, `redisTest` and `kafkaTest`. The aggregate HTML report is at `build/reports/jacoco/coreCoverage/html/index.html`.

The CI summary shows the percentage and covered lines against the 90% line-coverage target for `QuoteService`, `Reservations`, `Carts`, `Orders`, `Payments` and `Fulfilment`, including their nested types. CI publishes the HTML and XML as the `core-backend-coverage` artifact. The target is tracked as a metric while coverage is established.

The browser suite exercises the real HTTP application and disposable services separately. Payment outcomes and notification delivery are simulated. Browser and frontend test execution do not contribute to the Java coverage figure.

## Payment recovery scenarios

`postgresTest` runs the Cucumber scenarios in
`src/test/resources/features/payment-recovery.feature`. Testcontainers starts a fresh
PostgreSQL 17 instance for this suite and Flyway migrates it on startup. The
scenarios call the real HTTP API with synthetic customers and exercise approval
and rejection after a timeout, duplicate completion, stock reconciliation, and
cross-account access. Docker must be available in addition to the ordinary
disposable database used by the rest of `postgresTest`.

## Local SonarQube quality gate

With the disposable coverage dependencies running and a local SonarQube project
named `orderflow`, configure `SONAR_HOST_URL` and `SONAR_TOKEN` in your shell and run
`./gradlew sonar`. Gradle runs the backend suites, imports full backend JaCoCo
coverage, and waits for the configured gate. The scanner is opt-in. The default
CI path requires no SonarQube server or credentials.

The **SonarQube quality gate** workflow can also be launched from GitHub
Actions. It starts a disposable Community instance on the runner and runs the
Gradle gate against the full backend coverage report. The scan uses only that
runner's loopback interface. It needs no repository credentials or SonarCloud
project.
