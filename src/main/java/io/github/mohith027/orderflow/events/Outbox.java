package io.github.mohith027.orderflow.events;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("postgres")
class Outbox {
    private final JdbcClient db;

    Outbox(JdbcClient db) {
        this.db = db;
    }

    record Pending(long eventId, UUID orderId, int attempts, String traceParent) {}
    record Status(long eventId, String status, int attempts, OffsetDateTime availableAt, String lastError) {}

    @FunctionalInterface
    interface Sender {
        void send(Pending event) throws Exception;
    }

    @Transactional
    public boolean publishOne(Sender sender) {
        // Keep the claim until the broker acknowledges. Other relays can claim unrelated orders.
        var candidate = db.sql("""
                SELECT x.event_id, e.order_id, x.attempts, e.trace_parent FROM order_outbox x
                JOIN order_events e ON e.id = x.event_id
                WHERE x.status = 'PENDING' AND x.available_at <= clock_timestamp()
                  AND NOT EXISTS (
                    SELECT 1 FROM order_events earlier JOIN order_outbox pending ON pending.event_id = earlier.id
                    WHERE earlier.order_id = e.order_id AND earlier.id < e.id AND pending.status = 'PENDING'
                  )
                ORDER BY x.available_at, x.event_id LIMIT 1 FOR UPDATE OF x SKIP LOCKED
                """).query(Pending.class).optional();
        if (candidate.isEmpty()) return false;
        Pending event = candidate.get();
        try {
            sender.send(event);
        } catch (Exception failure) {
            int attempts = event.attempts() + 1;
            String errorType = failure.getClass().getSimpleName();
            db.sql("""
                    UPDATE order_outbox SET attempts = ?, status = ?,
                        available_at = clock_timestamp() + (? * interval '1 second'), last_error = ?
                    WHERE event_id = ?
                    """).params(attempts, attempts >= 5 ? "DEAD" : "PENDING", 1 << attempts,
                    errorType.substring(0, Math.min(80, errorType.length())),
                    event.eventId()).update();
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            return false;
        }
        // A crash after acknowledgement and before commit can redeliver the same event ID.
        db.sql("""
                UPDATE order_outbox SET status='PUBLISHED', published_at=clock_timestamp(), last_error=NULL
                WHERE event_id=?
                """).param(event.eventId()).update();
        return true;
    }

    List<Status> failed(int page, int size) {
        return db.sql("""
                SELECT event_id, status, attempts, available_at, last_error FROM order_outbox
                WHERE status='DEAD' ORDER BY event_id LIMIT ? OFFSET ?
                """).params(size, (long) page * size).query(Status.class).list();
    }

    @Transactional
    public void retry(long eventId) {
        if (db.sql("""
                UPDATE order_outbox SET status='PENDING', attempts=0, available_at=clock_timestamp(), last_error=NULL
                WHERE event_id=? AND status='DEAD'
                """).param(eventId).update() == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Event is not dead.");
        }
    }
}
