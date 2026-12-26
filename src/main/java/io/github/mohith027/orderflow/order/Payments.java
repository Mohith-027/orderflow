package io.github.mohith027.orderflow.order;

import java.util.UUID;

import io.github.mohith027.orderflow.inventory.Reservations;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("postgres")
public class Payments {
    private final JdbcClient db;
    private final Orders orders;
    private final Reservations reservations;

    Payments(JdbcClient db, Orders orders, Reservations reservations) {
        this.db = db;
        this.orders = orders;
        this.reservations = reservations;
    }

    public enum Outcome { SUCCESS, REJECTED, TIMEOUT }
    public enum Resolution { SUCCESS, REJECTED }
    public record Result(UUID orderId, String orderState, String paymentState, long amountPaise) {}
    record Payment(String requestedOutcome, String resolvedOutcome, String state, long amountPaise) {}
    record Candidate(UUID id, UUID accountId) {}

    @Transactional
    public Result start(UUID owner, UUID id, Outcome outcome) {
        var order = orders.header(owner, id, true);
        var previous = payment(id);
        if (previous != null) {
            if (!previous.requestedOutcome().equals(outcome.name())) {
                throw Orders.conflict("Payment was already started with a different outcome.");
            }
            return result(id, order.state(), previous);
        }
        if (!order.state().equals("AWAITING_PAYMENT")) throw Orders.conflict("Order is no longer payable.");
        if (expired(order)) {
            expire(order);
            return result(id, "EXPIRED", null);
        }
        db.sql("""
                INSERT INTO simulated_payments(order_id, requested_outcome, state, amount_paise)
                VALUES (?, ?, 'PENDING', ?)
                """).params(id, outcome.name(), order.subtotalPaise()).update();
        if (outcome == Outcome.TIMEOUT) {
            orders.append(id, "PAYMENT_TIMEOUT", owner);
            return result(id, order.state(), payment(id));
        }
        return resolveLocked(order, Resolution.valueOf(outcome.name()));
    }

    @Transactional
    public Result complete(UUID owner, UUID id, Resolution outcome) {
        var order = orders.header(owner, id, true);
        var previous = payment(id);
        if (previous == null) throw Orders.conflict("Start a simulated payment first.");
        if (previous.resolvedOutcome() != null) {
            if (!previous.resolvedOutcome().equals(outcome.name())) throw Orders.conflict("Conflicting callback.");
            return result(id, order.state(), previous);
        }
        return resolveLocked(order, outcome);
    }

    private Result resolveLocked(Orders.Header order, Resolution outcome) {
        UUID id = order.id();
        String next;
        String paymentState;
        if (outcome == Resolution.SUCCESS) {
            if (order.state().equals("AWAITING_PAYMENT") && reservations.consume(order.accountId(), order.reservationId())) {
                next = "PAID";
                paymentState = "CAPTURED";
                orders.append(id, "PAYMENT_CAPTURED", order.accountId());
            } else {
                // A late capture after the hold expired is compensated in the simulator.
                expire(order);
                next = order.state().equals("CANCELLED") ? "CANCELLED" : "EXPIRED";
                paymentState = "REFUNDED";
                orders.append(id, "PAYMENT_COMPENSATED", order.accountId());
            }
        } else {
            boolean timedOut = !order.state().equals("AWAITING_PAYMENT") || expired(order);
            if (timedOut) {
                expire(order);
                next = order.state().equals("CANCELLED") ? "CANCELLED" : "EXPIRED";
            } else {
                reservations.release(order.accountId(), order.reservationId());
                next = "PAYMENT_FAILED";
            }
            paymentState = "REJECTED";
            orders.append(id, "PAYMENT_REJECTED", order.accountId());
        }
        transition(id, next);
        db.sql("""
                UPDATE simulated_payments SET resolved_outcome = ?, state = ?, updated_at = now() WHERE order_id = ?
                """).params(outcome.name(), paymentState, id).update();
        return result(id, next, payment(id));
    }

    @Transactional
    public Result refund(UUID owner, UUID id) {
        var order = orders.header(owner, id, true);
        var previous = payment(id);
        if (order.state().equals("REFUNDED")) return result(id, order.state(), previous);
        if (!order.state().equals("PAID") || previous == null || !previous.state().equals("CAPTURED")) {
            throw Orders.conflict("Only a paid, undispatched order can be refunded.");
        }
        return refundLocked(order, owner);
    }

    // Called only after locking the order and validating the transition.
    Result refundLocked(Orders.Header order, UUID actor) {
        UUID id = order.id();
        var previous = payment(id);
        if (previous == null || !previous.state().equals("CAPTURED"))
            throw Orders.conflict("Captured payment required.");
        // Restock exactly once, in the same transaction. Sorted SKU locking matches reservation updates.
        for (var line : orders.detail(order.accountId(), id).items()) {
            int updated = db.sql("""
                    UPDATE inventory SET on_hand = on_hand + ?, version = version + 1
                    WHERE sku = ? AND on_hand <= 1000000000 - ?
                    """).params(line.quantity(), line.sku(), line.quantity()).update();
            if (updated != 1) throw Orders.conflict("Unable to restore inventory; contact an operator.");
        }
        transition(id, "REFUNDED");
        db.sql("UPDATE simulated_payments SET state = 'REFUNDED', updated_at = now() WHERE order_id = ?")
                .param(id).update();
        orders.append(id, "ORDER_REFUNDED", actor);
        return result(id, "REFUNDED", payment(id));
    }

    @Transactional
    public Result cancel(UUID owner, UUID id) {
        var order = orders.header(owner, id, true);
        if (order.state().equals("CANCELLED") || order.state().equals("REFUNDED")) return result(id, order.state(), payment(id));
        if (order.state().equals("PAID")) return refund(owner, id);
        if (!order.state().equals("AWAITING_PAYMENT")) throw Orders.conflict("Order cannot be cancelled.");
        reservations.release(owner, order.reservationId());
        transition(id, "CANCELLED");
        orders.append(id, "ORDER_CANCELLED", owner);
        return result(id, "CANCELLED", payment(id));
    }

    @Transactional
    public boolean expireOne() {
        var candidate = db.sql("""
                SELECT o.id, o.account_id FROM orders o JOIN reservations r ON r.id = o.reservation_id
                WHERE o.state = 'AWAITING_PAYMENT' AND r.expires_at <= clock_timestamp()
                ORDER BY r.expires_at, o.id LIMIT 1 FOR UPDATE OF o SKIP LOCKED
                """).query(Candidate.class).optional();
        if (candidate.isEmpty()) return false;
        var c = candidate.get();
        expire(orders.header(c.accountId(), c.id(), true));
        return true;
    }

    private boolean expired(Orders.Header order) {
        return db.sql("SELECT expires_at <= clock_timestamp() FROM reservations WHERE id = ?")
                .param(order.reservationId()).query(Boolean.class).single();
    }

    private void expire(Orders.Header order) {
        if (!order.state().equals("AWAITING_PAYMENT")) return;
        reservations.release(order.accountId(), order.reservationId());
        transition(order.id(), "EXPIRED");
        orders.append(order.id(), "ORDER_EXPIRED");
    }

    private void transition(UUID id, String state) {
        db.sql("UPDATE orders SET state = ? WHERE id = ?").params(state, id).update();
    }

    private Payment payment(UUID id) {
        return db.sql("""
                SELECT requested_outcome, resolved_outcome, state, amount_paise
                FROM simulated_payments WHERE order_id = ?
                """).param(id).query(Payment.class).optional().orElse(null);
    }

    private Result result(UUID id, String state, Payment payment) {
        return new Result(id, state, payment == null ? "NOT_STARTED" : payment.state(), payment == null ? 0 : payment.amountPaise());
    }
}
