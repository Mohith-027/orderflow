# Release verification

Verified on 26 December 2026. The checkout reliability changes and the four
assistant capabilities are in [the tested main commit](https://github.com/Mohith-027/orderflow/commit/11e2022ff373f1ef4f309279ade0d7e61cfbe42a).

## Release changes

- Checkout uses transactional stock reservations and idempotent order placement.
  Timed-out simulated payments can settle once, and rejection releases stock.
- The gateway isolates health probes and AI calls from the checkout circuit.
  The recovery test completes the circuit's trial requests before measuring
  steady-state load.
- The assistant recommends current in-stock products, explains customer-owned
  order activity, summarises operator reports, and returns cited policy excerpts.
  [Assistant setup and demo](assistant.md).

## Test evidence

| Verification | Result |
| --- | --- |
| Java 21 and Gradle, clean PostgreSQL and Flyway, Redis, and Kafka | Passed on main. The Cucumber payment tests use a fresh PostgreSQL container. |
| Browser checkout and operator fulfilment with AI disabled | Passed, including payment timeout and rejection, lost responses, dispatch, delivery, notifications, return and refund. |
| Container gateway, tracing, metrics, and k6 | Passed on main. Core backend Java line coverage was 97.7% (297/304). |
| AI integration and React tests | Passed with stubbed chat or embeddings. Policy retrieval used real PostgreSQL with pgvector. A loopback HTTP fixture verified the real Ollama adapter makes one attempt during an outage. |
| Live local provider | Passed with Ollama 0.40.26, `qwen2.5:1.5b` chat, `nomic-embed-text` embeddings, PostgreSQL 17.12 and pgvector. A new synthetic customer received a current notebook recommendation, completed checkout after a simulated timeout, requested a status explanation and received a cited return-policy answer. A synthetic operator received the expected report totals. |
| Browser with live models | Passed shopping-to-checkout, payment timeout recovery, order explanation, visible return-policy citation, operator summary, dispatch, delivery, tracking, return and simulated refund. |
| SonarQube quality gate | Passed against a disposable Community instance after running all backend coverage suites. [Quality gate run](https://github.com/Mohith-027/orderflow/actions/runs/51987473712). |
| Real provider absent | An AI-enabled API started on standard PostgreSQL. Assistant routes returned HTTP 503 and the checkout quote continued to return the correct price. On a fresh PostgreSQL 17 database with pgvector, Chromium showed all four fallbacks and still completed checkout, fulfilment and refunds. |

[Post-merge CI](https://github.com/Mohith-027/orderflow/actions/runs/51986212996)
covers the container and browser workflows. The live local provider test used a
small synthetic catalogue and the four demo policy passages. It establishes
behavior for the recorded prompts and models.

## Repeat the demo

Start from the [local setup](local-setup.md), use the
[container guide](containers.md) for the database and gateway, and follow the
[AI setup](assistant.md) for a local Ollama instance and the policy index.
The [test guide](testing.md) describes the coverage report and SonarQube gate.
