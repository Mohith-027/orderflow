CREATE TABLE inventory (
    sku VARCHAR(32) PRIMARY KEY REFERENCES products(sku) ON DELETE CASCADE,
    on_hand INTEGER NOT NULL CHECK (on_hand BETWEEN 0 AND 1000000000),
    reserved INTEGER NOT NULL DEFAULT 0 CHECK (reserved BETWEEN 0 AND on_hand),
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0)
);

INSERT INTO inventory(sku, on_hand)
SELECT sku, 25 FROM products WHERE sku IN ('PEN-01', 'MUG-01', 'BOOK-01');

CREATE TABLE reservations (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES accounts(id),
    state VARCHAR(12) NOT NULL DEFAULT 'HELD' CHECK (state IN ('HELD', 'RELEASED', 'EXPIRED', 'CONSUMED')),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT (statement_timestamp() + INTERVAL '15 minutes')
);
CREATE INDEX reservations_expiry_idx ON reservations(expires_at, id) WHERE state = 'HELD';
CREATE INDEX reservations_owner_idx ON reservations(account_id, id);

CREATE TABLE reservation_lines (
    reservation_id UUID NOT NULL REFERENCES reservations(id) ON DELETE CASCADE,
    sku VARCHAR(32) NOT NULL REFERENCES inventory(sku),
    quantity INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 99),
    PRIMARY KEY (reservation_id, sku)
);
