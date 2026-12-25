CREATE TABLE products (
    sku VARCHAR(32) PRIMARY KEY CHECK (sku ~ '^[A-Z0-9][A-Z0-9-]{0,31}$'),
    name VARCHAR(120) NOT NULL CHECK (btrim(name) <> ''),
    unit_price_paise BIGINT NOT NULL CHECK (unit_price_paise BETWEEN 1 AND 1000000000000),
    version BIGINT NOT NULL DEFAULT 0
);
