package io.github.mohith027.orderflow.events;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("postgres")
class Notifications {
    private final JdbcClient db;

    Notifications(JdbcClient db) {
        this.db = db;
    }

    record Event(UUID accountId, boolean orderUpdates) {}
    record Notice(long eventId, UUID orderId, String eventType, OffsetDateTime occurredAt, OffsetDateTime deliveredAt) {}

    @Transactional
    public void receive(UUID orderId, long eventId) {
        Event event = db.sql("""
                SELECT o.account_id, a.order_updates FROM order_events e
                JOIN orders o ON o.id=e.order_id JOIN accounts a ON a.id=o.account_id
                WHERE e.id=? AND o.id=?
                """).params(eventId, orderId).query(Event.class).optional()
                .orElseThrow(() -> new IllegalArgumentException("Unknown order event reference."));
        int inserted = db.sql("""
                INSERT INTO order_event_receipts(event_id) VALUES (?) ON CONFLICT DO NOTHING
                """).param(eventId).update();
        // Receipt and simulated delivery commit together; offset acknowledgement comes later.
        if (inserted == 1 && event.orderUpdates()) {
            db.sql("INSERT INTO local_notifications(event_id, account_id) VALUES (?, ?)")
                    .params(eventId, event.accountId()).update();
        }
    }

    List<Notice> list(UUID owner, int page, int size) {
        return db.sql("""
                SELECT e.id AS event_id, e.order_id, e.event_type, e.occurred_at, n.delivered_at
                FROM local_notifications n JOIN order_events e ON e.id=n.event_id
                WHERE n.account_id=? ORDER BY n.event_id DESC LIMIT ? OFFSET ?
                """).params(owner, size, (long) page * size).query(Notice.class).list();
    }
}
