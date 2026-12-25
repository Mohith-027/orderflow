# Inventory and reservations

Use the [PostgreSQL profile and local admin setup](accounts.md). The three original demo products start with 25 units each. Imported products start with zero available units. Stock and product prices have independent versions.

1. With an admin bearer token, GET `/api/v1/admin/inventory/PEN-01`. The response includes `onHand`, `reserved`, `available` and `version`.
2. PUT JSON to the same URL with the new physical count and the version just read. For example, on a fresh database send `{"onHand":30,"version":0}`.
3. Expect 200 with version 1. Repeating the stale request returns 409. Reload before editing again. Reducing the physical count below the number held also returns 409.

## Checkout integration

`Reservations` is an internal service. Public browsing and quotes do not hold stock. The order service must claim the customer's idempotency key before calling `hold` once inside its transaction. Pass a validated map of distinct SKUs and quantities. Persist the returned reservation ID with the order. Orders and payment callbacks are separate roadmap items.

A hold lasts 15 minutes. Only a held, unexpired reservation can be consumed. Consumption subtracts both held and physical quantities. Release and expiry only subtract held quantities. The owner and state predicates protect against duplicate callbacks. A false return means the transition did not happen. Check the order state before deciding whether to retry or compensate payment.

## Concurrency choices

- An optimistic version works well for human edits. A stale count returns a conflict without holding a lock while the operator thinks.
- A read with `FOR UPDATE` followed by a write can serialize reservations, but takes an extra query per SKU. Instead a conditional UPDATE checks available stock and increments the held count together. At PostgreSQL's default READ COMMITTED isolation, a competing update rechecks its predicate after waiting for the row. A shortage rolls back the whole transaction.
- Every operation touches SKU rows in ASCII order to avoid opposite lock ordering. Expiry uses `FOR UPDATE SKIP LOCKED` to let workers claim different reservations. Each sweep handles at most 100 in separate transactions every 30 seconds. A late sweep cannot allow a sale after expiry.

Run `./gradlew postgresTest --tests '*ReservationsTests'` against the [disposable test database](local-setup.md). The suite uses separate committing worker transactions for the last-unit race and explicit timestamps for expiry. It also checks rollback, ownership, repeated transitions, admin permissions and stale writes.
