# Checkout API

Use a synthetic customer and a fresh PostgreSQL catalogue. Create an address via GET/POST `/api/v1/me/addresses`, then save the reviewed cart as described in [accounts](accounts.md#customer-cart).

POST `/api/v1/me/orders` with a bearer token and JSON:

```json
{"idempotencyKey":"96d5486b-1b10-4374-a183-cb73babeb1e5","cartVersion":1,"addressId":"<saved-address-uuid>"}
```

Generate a unique UUID per intended order and retain it when retrying that exact payload. The response (200 for both creation and replay) contains an order ID, state, INR subtotal in paise, immutable address and item snapshots, hold expiry, and dated events. A replay returns the same order even if the cart has been cleared or the address deleted. Reusing a key with different input returns 409. Another customer's address or order returns 404.

Placing an order locks the account and cart, verifies current prices, reserves stock, persists the order and event, then clears the cart in the same database transaction. A failure rolls back all these changes. No AI or payment service is called here. GET `/api/v1/me/orders?page=0&size=20` lists only the customer's orders, and GET `/api/v1/me/orders/{id}` returns details.

Verify with `./gradlew postgresTest --tests '*OrderApiTests'`.

## Simulated payments and refunds

All payment endpoints require the same customer bearer token. There is no external payment processor, card entry, credential or real money transfer.

- PUT `/api/v1/me/orders/{id}/payment` with `{"outcome":"SUCCESS"}` captures the simulated amount and consumes the hold. `REJECTED` releases the hold. `TIMEOUT` records a pending attempt while the stock remains held.
- Repeat the same request safely. The order ID identifies the single payment, and the amount comes from the saved order. A different start outcome on an existing payment returns 409.
- Resolve a pending timeout with PUT `/api/v1/me/orders/{id}/payment/completion` and `{"outcome":"SUCCESS"}` or `{"outcome":"REJECTED"}`. Repeated identical completions do not charge or release stock twice. Conflicting completions return 409.
- The scheduler expires unpaid orders after the reservation deadline. A success arriving after expiry is compensated by a simulated refund, with the order remaining EXPIRED. The payment and order event record the compensation.
- PUT `/api/v1/me/orders/{id}/refund` refunds a paid, undispatched order in full and restores inventory. Repeating the request returns the same outcome.

Payment actions lock the order row before any inventory transition. The simulated ledger, inventory changes, order state and events commit or roll back together. When fulfilment is added, the refund guard must also handle shipment/return states.

The PostgreSQL tests exercise success, rejection, timeout recovery, duplicate requests, cross-account access, expiry and late compensation. They use genuine database transactions and a deliberately simulated provider.

## Browser demo

Sign in to the storefront and add a seeded item to the cart. Open Checkout, choose a saved address or create a synthetic one, and place the order. If a response is lost while the checkout dialog is open, Retry same order sends the identical UUID and request. If the dialog is closed, check Orders before attempting another purchase.

Use the simulated payment buttons to demonstrate success, rejection, or timeout. Resolve a timeout from the order detail, refresh the status, or return through order history. A paid order has a full simulated refund action. The CI browser smoke test demonstrates a real PostgreSQL-backed checkout, timeout resolution and refund with the simulated provider.
