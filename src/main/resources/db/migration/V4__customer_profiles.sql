ALTER TABLE accounts
    ADD COLUMN display_name VARCHAR(80) CHECK (btrim(display_name) <> ''),
    ADD COLUMN order_updates BOOLEAN NOT NULL DEFAULT true;

CREATE TABLE addresses (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    recipient VARCHAR(80) NOT NULL CHECK (btrim(recipient) <> ''),
    street VARCHAR(200) NOT NULL CHECK (btrim(street) <> ''),
    city VARCHAR(80) NOT NULL CHECK (btrim(city) <> ''),
    region VARCHAR(80) NOT NULL CHECK (btrim(region) <> ''),
    pin VARCHAR(6) NOT NULL CHECK (pin ~ '^[1-9][0-9]{5}$')
);
CREATE INDEX addresses_owner_idx ON addresses(account_id, id);
