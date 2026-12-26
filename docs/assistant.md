# Shopping assistant

OrderFlow starts with AI disabled. For a local demo, run Ollama on
`127.0.0.1:11434` with an already installed local model and start the API with
`--spring.profiles.active=postgres,ai-local`. Set `ORDERFLOW_AI_MODEL` if the model
name differs from `qwen2.5:1.5b`. The application does not pull models.

Sign in as a synthetic customer, open **Shopping assistant**, and request
something such as “a low-cost pen”. The service supplies a bounded set of
in-stock candidates to Spring AI and accepts only candidate product codes from
its response. It rereads stock and prices before returning up to three results.
The shortlist uses lexical matches and price ordering, so coverage depends on
the catalogue and request wording. The assistant receives the question and
catalogue evidence. No account details are included.

The UI falls back to normal browsing when the assistant is unavailable. Model
calls have bounded concurrency and HTTP timeouts. Checkout, payments, and
catalogue browsing have no dependency on the assistant.

The PostgreSQL integration suite uses a stubbed `ChatModel` for selection,
no-match responses and outages. Frontend tests stub the HTTP API. Live local
Ollama quality and performance require a separate demo run.

## Order explanations

Open a signed-in customer's order and select **Explain order status**. The API
verifies ownership before invoking the model. The model receives only the
current order state and up to 12 known activity events with timestamps. The
server supplies the status text and renders any selected event from the
recorded timeline. If the model supplies no valid citation, the response shows
only the current state. The original activity remains available during an outage.

## Operator sales and stock summaries

From the admin dashboard, open **Operations assistant** and choose a sales
window. The report counts orders placed in that window and uses their latest
simulated payment state. Gross includes captured payments, including those
later refunded. Net subtracts those refunds. Inventory is a point-in-time
snapshot. Low stock means one to five units are available after reservations.
The model selects which section to show first. All totals and stock rows come
from one repeatable-read report, with no customer identities or addresses.

## Cited policy support

Start the API with `postgres,ai-local,ai-rag` against PostgreSQL 17 with pgvector
available. With the local database credentials from [local setup](local-setup.md),
use `docker compose -f compose.yaml -f compose.rag.yaml up -d --wait postgres`.
Install the local
`nomic-embed-text` model in Ollama before using it. An alternate model set via
`ORDERFLOW_AI_EMBEDDING_MODEL` must return 768-dimensional vectors. Sign in as a
synthetic operator and POST to `/api/v1/admin/assistant/policy-index` with its
bearer token. This creates a separate Flyway schema and embeds four synthetic
policy passages. Repeat indexing whenever the embedding model changes. The
core application's migrations and checkout run on standard PostgreSQL.

A signed-in customer can open **Policy support**. Each request retrieves up to
three close passages from pgvector and asks the local chat model to select a
source. The server returns only the exact selected excerpt and citation.
Questions with inadequate evidence receive an explicit abstention. Requests
have no shared history and the prompts contain no account or order data.
Testcontainers exercises real pgvector retrieval with stubbed embeddings and
chat. The suite does not check live model quality. On the container gateway, AI routes
have a separate circuit breaker so timeouts do not consume the checkout route's
failure budget.

## Browser acceptance with local models

Use a disposable, freshly seeded database for each run. Install the default
chat and embedding models in Ollama, start the API on port 8080 with
`postgres,ai-local,ai-rag`, and index the policies as described above. Export
`ORDERFLOW_SMOKE_ADMIN_EMAIL` and `ORDERFLOW_SMOKE_ADMIN_PASSWORD` for the
synthetic operator. Build the storefront before running the smoke test.

```sh
npm --prefix web ci --ignore-scripts
npm --prefix web run build
ORDERFLOW_SMOKE_ASSISTANT=live npm --prefix web run smoke
```

The live run checks the notebook recommendation and price, a cited return
policy, the pending-payment explanation and the operator's sales and inventory
summary. It continues through payment recovery, rejection, checkout retry
after a lost response, delivery, tracking, a return and a simulated refund.

Repeat with the same API profiles and Ollama stopped, using a fresh database
and `ORDERFLOW_SMOKE_ASSISTANT=unavailable`. The script checks the visible
fallbacks while completing the same customer and operator journeys. Restart
with only `postgres` and leave `ORDERFLOW_SMOKE_ASSISTANT` unset for the
AI-disabled baseline. See the [storefront setup](../README.md#storefront) for
the browser executable and preview server options.

### Acceptance evidence · 26 December 2026

| Check | Result |
| --- | --- |
| Local Chromium, fresh PostgreSQL 17 with pgvector and Ollama | All four assistant flows passed with real `qwen2.5:1.5b` chat and `nomic-embed-text` embeddings. |
| Local Chromium during an Ollama outage | All four assistant fallbacks appeared. Checkout and fulfilment passed, including retry after a lost checkout response. |
| Local Chromium with the PostgreSQL profile alone | The customer and operator checkout, delivery, tracking, return and refund journeys passed. |
| Java 21 and the Gradle wrapper | Sample and selected PostgreSQL assistant integration tests passed. The assistant integration tests use stubbed models. |
| Storefront checks | All 13 Vitest tests passed with stubbed HTTP responses. The TypeScript and Vite production build passed. |
| [GitHub Actions on the assistant release](https://github.com/Mohith-027/orderflow/actions/runs/51986212996) | PostgreSQL, Redis, Kafka, browser and container suites passed. Coverage across the tracked core Java classes was 97.7% (297/304 lines). |

The local browser runs used a direct API connection and simulated payments.
The container CI run exercised the gateway, Kafka notifications, tracing and
load with AI disabled. Live model output was verified with the bundled
synthetic catalogue and policy corpus.
