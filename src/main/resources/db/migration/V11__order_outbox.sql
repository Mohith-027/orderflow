CREATE TABLE order_outbox (
    event_id BIGINT PRIMARY KEY REFERENCES order_events(id) ON DELETE CASCADE,
    status VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PUBLISHED','DEAD')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5),
    available_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    published_at TIMESTAMPTZ,
    last_error VARCHAR(80)
);
CREATE INDEX order_outbox_due_idx ON order_outbox(available_at, event_id) WHERE status = 'PENDING';

-- Inserted in the same transaction as the authoritative event, including old events on upgrade.
INSERT INTO order_outbox(event_id) SELECT id FROM order_events;
CREATE FUNCTION queue_order_event() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO order_outbox(event_id) VALUES (NEW.id);
    RETURN NEW;
END;
$$;
CREATE TRIGGER queue_order_event AFTER INSERT ON order_events
FOR EACH ROW EXECUTE FUNCTION queue_order_event();

CREATE TABLE order_event_receipts (
    event_id BIGINT PRIMARY KEY REFERENCES order_events(id) ON DELETE CASCADE,
    received_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE local_notifications (
    event_id BIGINT PRIMARY KEY REFERENCES order_event_receipts(event_id) ON DELETE CASCADE,
    account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    delivered_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX local_notifications_owner_idx ON local_notifications(account_id, event_id DESC);
