# Fulfilment and returns

The operator endpoints require an ADMIN bearer token; customers cannot read operator order data or dispatch orders. Customer order detail remains owner-scoped.

| Action | Endpoint (PUT) | Valid starting state | Result |
| --- | --- | --- | --- |
| Cancel unpaid order | /api/v1/me/orders/{id}/cancel | AWAITING_PAYMENT | CANCELLED, reservation released |
| Cancel paid order | /api/v1/me/orders/{id}/refund | PAID | REFUNDED, inventory restored |
| Dispatch | /api/v1/admin/orders/{id}/dispatch | PAID | SHIPPED, synthetic tracking code |
| Deliver | /api/v1/admin/orders/{id}/deliver | SHIPPED | DELIVERED |
| Request return | /api/v1/me/orders/{id}/return | DELIVERED | RETURN_REQUESTED |
| Receive return | /api/v1/admin/orders/{id}/receive-return | RETURN_REQUESTED | REFUNDED, returned timestamp, inventory restored |

All transitions serialize on the order row. Duplicate actions in the resulting state do not repeat the inventory movement or audit event. Dispatch and refund cannot both succeed; once shipped, the return workflow is required. A late simulated capture on a cancelled order is compensated without changing its cancellation state. No actual carrier or payment provider is contacted.

GET /api/v1/admin/orders?page=0&size=20 lists summaries for an operator; GET /api/v1/admin/orders/{id} returns detail. Customer detail includes shipment tracking, shipped/delivered/returned timestamps, payment state and chronological events. Actor IDs are stored on new user-driven events for the local audit trail (not exposed to customers); prior and automatically generated events may have no actor.

Run the PostgreSQL suite with the documented disposable test database. OrderApiTests exercises unauthorised actions, cancellation, callbacks, dispatch, delivery, return, refund and exact stock restoration.

The storefront shows tracking details and return/cancel controls. Sign in as a locally promoted operator to open the Admin dashboard, manage orders and edit the product and inventory versions. The operator and customer browser journey runs in CI with a generated synthetic operator password and a disposable database. For a local operator smoke, set ORDERFLOW_SMOKE_ADMIN_EMAIL and ORDERFLOW_SMOKE_ADMIN_PASSWORD to the credentials of a synthetic test administrator before running npm --prefix web run smoke.
