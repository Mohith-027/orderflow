CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    email VARCHAR(254) UNIQUE NOT NULL CHECK (email = lower(btrim(email)) AND email <> ''),
    password_hash TEXT NOT NULL,
    role VARCHAR(16) NOT NULL DEFAULT 'CUSTOMER' CHECK (role IN ('CUSTOMER', 'ADMIN')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
