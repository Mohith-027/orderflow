ALTER TABLE orders DROP CONSTRAINT orders_state_check;
ALTER TABLE orders ADD CONSTRAINT orders_state_check CHECK (state IN
    ('AWAITING_PAYMENT','PAID','PAYMENT_FAILED','EXPIRED','CANCELLED','SHIPPED','DELIVERED','RETURN_REQUESTED','REFUNDED'));
ALTER TABLE order_events ADD COLUMN actor_id UUID;
CREATE TABLE shipments (
    order_id UUID PRIMARY KEY REFERENCES orders(id) ON DELETE CASCADE,
    tracking_code VARCHAR(48) UNIQUE NOT NULL,
    shipped_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    delivered_at TIMESTAMPTZ,
    returned_at TIMESTAMPTZ,
    CHECK (delivered_at IS NULL OR delivered_at >= shipped_at),
    CHECK (returned_at IS NULL OR (delivered_at IS NOT NULL AND returned_at >= delivered_at))
);
CREATE INDEX orders_created_idx ON orders(created_at DESC, id);
