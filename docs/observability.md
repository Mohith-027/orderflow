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
