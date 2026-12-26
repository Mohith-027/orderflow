# Checkout API

Use a synthetic customer and a fresh PostgreSQL catalogue. Create an address via GET/POST `/api/v1/me/addresses`, then save the reviewed cart as described in [accounts](accounts.md#customer-cart).

POST `/api/v1/me/orders` with a bearer token and JSON:

```json
{"idempotencyKey":"96d5486b-1b10-4374-a183-cb73babeb1e5","cartVersion":1,"addressId":"<saved-address-uuid>"}
```

Generate a unique UUID per intended order and retain it when retrying that exact payload. The response (200 for both creation and replay) contains an order ID, state, INR subtotal in paise, immutable address and item snapshots, hold expiry, and dated events. A replay returns the same order even if the cart has been cleared or the address deleted. Reusing a key with different input returns 409. Another customer's address or order returns 404.

Placing an order locks the account and cart, verifies current prices, reserves stock, persists the order and event, then clears the cart in the same database transaction. A failure rolls back all these changes. No AI or payment service is called here. GET `/api/v1/me/orders?page=0&size=20` lists only the customer's orders, and GET `/api/v1/me/orders/{id}` returns details.

Verify with `./gradlew postgresTest --tests '*OrderApiTests'`.
