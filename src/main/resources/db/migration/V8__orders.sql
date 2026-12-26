CREATE TABLE orders (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES accounts(id),
    idempotency_key UUID NOT NULL,
    cart_version BIGINT NOT NULL,
    address_id UUID NOT NULL,
    reservation_id UUID NOT NULL UNIQUE REFERENCES reservations(id),
    state VARCHAR(24) NOT NULL DEFAULT 'AWAITING_PAYMENT'
        CHECK (state IN ('AWAITING_PAYMENT','PAID','PAYMENT_FAILED','EXPIRED','REFUNDED')),
    subtotal_paise BIGINT NOT NULL CHECK (subtotal_paise > 0),
    recipient VARCHAR(80) NOT NULL,
    street VARCHAR(200) NOT NULL,
    city VARCHAR(80) NOT NULL,
    region VARCHAR(80) NOT NULL,
    pin VARCHAR(6) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (account_id, idempotency_key)
);
CREATE INDEX orders_owner_created_idx ON orders(account_id, created_at DESC, id);
CREATE INDEX orders_pending_idx ON orders(reservation_id) WHERE state = 'AWAITING_PAYMENT';

CREATE TABLE order_lines (
    order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    sku VARCHAR(32) NOT NULL,
    name VARCHAR(120) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 99),
    unit_price_paise BIGINT NOT NULL CHECK (unit_price_paise > 0),
    PRIMARY KEY (order_id, sku)
);

CREATE TABLE order_events (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    event_type VARCHAR(48) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX order_events_order_idx ON order_events(order_id, id);
