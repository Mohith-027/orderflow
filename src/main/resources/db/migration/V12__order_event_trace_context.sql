-- Existing events have no trace parent and can still be published and consumed.
ALTER TABLE order_events ADD COLUMN trace_parent VARCHAR(55);
