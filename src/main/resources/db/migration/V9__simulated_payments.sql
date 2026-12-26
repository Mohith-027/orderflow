CREATE TABLE simulated_payments (
    order_id UUID PRIMARY KEY REFERENCES orders(id) ON DELETE CASCADE,
    requested_outcome VARCHAR(12) NOT NULL CHECK (requested_outcome IN ('SUCCESS','REJECTED','TIMEOUT')),
    resolved_outcome VARCHAR(12) CHECK (resolved_outcome IN ('SUCCESS','REJECTED')),
    state VARCHAR(12) NOT NULL CHECK (state IN ('PENDING','CAPTURED','REJECTED','REFUNDED')),
    amount_paise BIGINT NOT NULL CHECK (amount_paise > 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
