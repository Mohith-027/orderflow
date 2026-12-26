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
