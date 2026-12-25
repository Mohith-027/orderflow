# Local account API

Start the [PostgreSQL profile](local-setup.md) and use synthetic data only. The sample profile keeps its public quote API. All paths below start with `/api/v1`. Send JSON with `Content-Type: application/json`.

1. POST to `/accounts` with `email` (e.g. `reader@example.test`) and a randomly generated local `password` (12–128 characters). The response contains an ID, lower-case email and role. Duplicate emails return 409. The server assigns CUSTOMER and stores a salted PBKDF2 hash.
2. POST the same fields to `/auth/login`. Keep the returned `accessToken` in memory. Send `Authorization: Bearer <accessToken>` on protected requests.
3. GET `/me` to inspect the authenticated account. Missing or invalid tokens return 401. Disallowed roles return 403.

Spring Security operates as an OAuth2 resource server. The local login endpoint issues 15-minute RSA-signed JWTs and is designed for a single development instance. Restarting the API invalidates tokens. Each authenticated request reads the current role from PostgreSQL. There is no public role assignment, refresh token, external identity provider or third-party login. Before public hosting, use TLS, rate limits and a managed issuer with key rotation.

Run `./gradlew clean build postgresTest` with the disposable database described in the setup guide. Tests register synthetic accounts, use real password hashing and exercise the bearer filter through MockMvc.
