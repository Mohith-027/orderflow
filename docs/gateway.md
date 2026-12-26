# Spring Cloud Gateway

The full Docker stack places Spring Cloud Gateway between Nginx and the private API. The original host-based workflow still runs the API directly with Java 21 and Vite.

| Boundary | Responsibility |
| --- | --- |
| Nginx | Serve the storefront and forward the same-origin API and health requests. |
| Gateway | Route HTTP, validate JWT signature, issuer and expiry on protected routes, rate-limit public authentication writes, and return a bounded failure response when the API is unreachable. |
| API | Issue tokens, look up the current account and role, enforce resource ownership and own every business transaction. Its private signing-key endpoint returns public key material only. |
| Redis | Track a shared authentication token bucket. The default capacity is 20, with a refill of 4 requests per second. |

The rate limit applies to account creation and login. Adjust it with `ORDERFLOW_AUTH_RATE` and `ORDERFLOW_AUTH_BURST` on the gateway service. The shared bucket is suitable for the demo. A public deployment needs per-client or per-account abuse controls at the edge. The Gateway Redis limiter permits the request if Redis operations fail. Checkout requests bypass this limiter.

The API connection has a one-second connect timeout and a ten-second response budget. Resilience4j opens the shared circuit when at least five calls have been recorded and at least half the recorded calls have failed. It permits trial requests after five seconds. The gateway returns HTTP 503 with problem details during an upstream connection failure or open circuit. It has no automatic retries. When a checkout response is uncertain, use the original idempotency key and payload.

The container CI journey sends valid customer and operator sessions through the gateway. It also checks missing and invalid bearer tokens, the private key-discovery route boundary, a saturated authentication bucket, and HTTP failure and recovery after stopping and restarting the backend.
