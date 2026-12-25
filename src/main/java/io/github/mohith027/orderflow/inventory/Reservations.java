package io.github.mohith027.orderflow.inventory;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("postgres")
public class Reservations {
    private final JdbcClient db;

    Reservations(JdbcClient db) {
        this.db = db;
    }

    // Called inside checkout, after the order's idempotency key has been claimed.
    @Transactional
    public UUID hold(UUID owner, Map<String, Integer> quantities) {
        var lines = new TreeMap<>(quantities);
        if (lines.isEmpty() || lines.size() > 20
                || lines.values().stream().anyMatch(q -> q == null || q < 1 || q > 99)) {
            throw new IllegalArgumentException("Invalid reservation quantities");
        }
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO reservations(id, account_id) VALUES (?, ?)").params(id, owner).update();
        lines.forEach((sku, quantity) -> {
            int changed = db.sql("""
                    UPDATE inventory SET reserved = reserved + ?, version = version + 1
                    WHERE sku = ? AND on_hand - reserved >= ?
                    """).params(quantity, sku, quantity).update();
            if (changed != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock for " + sku);
            }
            db.sql("INSERT INTO reservation_lines(reservation_id, sku, quantity) VALUES (?, ?, ?)")
                    .params(id, sku, quantity).update();
        });
        return id;
    }

    @Transactional
    public boolean release(UUID owner, UUID id) {
        return finish(owner, id, "RELEASED");
    }

    @Transactional
    public boolean consume(UUID owner, UUID id) {
        return finish(owner, id, "CONSUMED");
    }

    record Candidate(UUID accountId, UUID id) {}
    record Line(String sku, int quantity) {}

    @Transactional
    public boolean expireOne() {
        return db.sql("""
                SELECT account_id, id FROM reservations
                WHERE state = 'HELD' AND expires_at <= statement_timestamp()
                ORDER BY expires_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                """).query(Candidate.class).optional()
                .map(row -> finish(row.accountId(), row.id(), "EXPIRED")).orElse(false);
    }

    private boolean finish(UUID owner, UUID id, String state) {
        // Only the winner of this transition may modify inventory.
        int changed = db.sql("""
                UPDATE reservations SET state = ?
                WHERE account_id = ? AND id = ? AND state = 'HELD'
                  AND (? <> 'CONSUMED' OR expires_at > clock_timestamp())
                """).params(state, owner, id, state).update();
        if (changed == 0) return false;

        List<Line> lines = db.sql("""
                SELECT sku, quantity FROM reservation_lines WHERE reservation_id = ?
                ORDER BY sku COLLATE "C"
                """).param(id).query(Line.class).list();
        for (Line line : lines) {
            int sold = state.equals("CONSUMED") ? line.quantity() : 0;
            int updated = db.sql("""
                    UPDATE inventory SET reserved = reserved - ?, on_hand = on_hand - ?, version = version + 1
                    WHERE sku = ?
                    """).params(line.quantity(), sold, line.sku()).update();
            if (updated != 1) throw new IllegalStateException("Missing reserved inventory");
        }
        return true;
    }
}
