CREATE TABLE carts (
    account_id UUID PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE cart_items (
    account_id UUID NOT NULL REFERENCES carts(account_id) ON DELETE CASCADE,
    sku VARCHAR(32) NOT NULL REFERENCES products(sku),
    quantity INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 99),
    accepted_price_paise BIGINT NOT NULL CHECK (accepted_price_paise BETWEEN 1 AND 1000000000000),
    PRIMARY KEY (account_id, sku)
);
