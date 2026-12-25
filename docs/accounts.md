# Local account API

Start the [PostgreSQL profile](local-setup.md) and use synthetic data only. The sample profile keeps its public quote API. All paths below start with `/api/v1`. Send JSON with `Content-Type: application/json`.

1. POST to `/accounts` with `email` (e.g. `reader@example.test`) and a randomly generated local `password` (12–128 characters). The response contains an ID, lower-case email and role. Duplicate emails return 409. The server assigns CUSTOMER and stores a salted PBKDF2 hash.
2. POST the same fields to `/auth/login`. Keep the returned `accessToken` in memory. Send `Authorization: Bearer <accessToken>` on protected requests.
3. GET `/me` to inspect the authenticated account. Missing or invalid tokens return 401. Disallowed roles return 403.

Spring Security operates as an OAuth2 resource server. The local login endpoint issues 15-minute RSA-signed JWTs and is designed for a single development instance. Restarting the API invalidates tokens. Each authenticated request reads the current role from PostgreSQL. There is no public role assignment, refresh token, external identity provider or third-party login. Before public hosting, use TLS, rate limits and a managed issuer with key rotation.

Run `./gradlew clean build postgresTest` with the disposable database described in the setup guide. Tests register synthetic accounts, use real password hashing and exercise the bearer filter through MockMvc.

## Customer data

GET or PUT `/me/profile` for a display name and order update preference. A new profile starts with a null name and updates enabled. To replace both fields, send `{"displayName":"Demo","orderUpdates":false}`.

GET `/me/addresses` to list saved Indian addresses. POST the example below to create one. Use its returned ID at `/me/addresses/{id}` with GET, PUT (full replacement) or DELETE. A missing address and another customer's address both return 404. The account ID comes exclusively from the authenticated principal.

```json
{"recipient":"Demo","street":"1 Example Lane","city":"Test City","region":"Demo","pin":"500001"}
```

Malformed or incomplete requests return 400 with a problem response. Put the six-digit PIN in a string. These addresses are editable. Checkout must snapshot the selected address before fulfilment.

## Catalogue and administration

Public PostgreSQL endpoints include GET `/categories`, GET `/products/{sku}` and GET `/products`. Try `/api/v1/products?q=pen&category=stationery&minPaise=100&maxPaise=2000&sort=PRICE_ASC&page=0&size=10`. Search matches literal text in names and SKUs, ignoring case. Prices include both bounds. Sort options are NAME (default), PRICE_ASC and PRICE_DESC, with SKU as the tie-breaker. Pages start at zero and contain up to 100 items. The response includes `items`, `total`, `page` and `size`.

For a disposable local demo, register a separate synthetic operator, then run the following SQL only on the demo database. The next request uses the new role.

```sql
UPDATE accounts SET role = 'ADMIN' WHERE email = 'operator@example.test';
```

Read the current product and send PUT `/api/v1/admin/products/PEN-01` with an admin bearer token and the version you just read. Example for a fresh catalogue

```json
{"name":"Demo pen","category":"stationery","unitPricePaise":1650,"version":0}
```

A changed row returns the incremented version. On 409, reload the product and review the newer data before editing. Quotes use current prices.

### Import new products

As an admin, POST JSON to `/api/v1/admin/products/import` with your bearer token.

```json
{"products":[{"sku":"STAND-01","name":"Desk stand","category":"office","unitPricePaise":35000}]}
```

Expect 201 and `{"imported":1}`. Verify with GET `/api/v1/products/STAND-01`. A synchronous Spring Batch tasklet writes 1–500 new products in one transaction. A duplicate within the request or invalid field returns 400. An existing SKU returns 409 and rolls back the entire import. Use the versioned PUT endpoint for edits. Each job has isolated, in-memory metadata and no restart history. After a lost response, check the catalogue before retrying.

## Customer cart

With a customer bearer token GET `/api/v1/me/cart`. A new or expired cart has version 0, no items and a zero subtotal. To replace it, PUT the complete list to the same URL. Use the version from GET and prices the customer has reviewed.

```json
{"version":0,"items":[{"sku":"PEN-01","quantity":2,"expectedUnitPricePaise":1575}]}
```

A fresh catalogue returns 3150 paise. Save the returned version for the next edit. Send an empty list to clear the cart. Up to 20 distinct products are allowed, with 1–99 units each. The server calculates the subtotal from current prices. If another tab edits the cart, a price changes or a SKU disappears, the write returns 409 and preserves the previous cart. Reload and review before resubmitting. GET flags changed lines with `priceChanged`.

Carts expire seven days after the last successful write. Expired rows are ignored and replaced on the next edit. Adding an item does not reserve stock. The internal `Carts.forCheckout` method requires an active transaction and locks the cart and current product prices for the order service. It rejects empty, stale, expired and repriced carts. Order placement and Redis integration are still pending.

Verify with `./gradlew postgresTest --tests '*CartApiTests'` on the [disposable database](local-setup.md).
