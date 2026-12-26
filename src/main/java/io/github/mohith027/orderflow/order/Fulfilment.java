package io.github.mohith027.orderflow.order;

import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("postgres")
class Fulfilment {
    private final JdbcClient db;
    private final Orders orders;
    private final Payments payments;

    Fulfilment(JdbcClient db, Orders orders, Payments payments) {
        this.db = db;
        this.orders = orders;
        this.payments = payments;
    }

    List<Orders.Summary> list(int page, int size) {
        return db.sql("""
                SELECT id, state, subtotal_paise, created_at FROM orders
                ORDER BY created_at DESC, id LIMIT ? OFFSET ?
                """).params(size, (long) page * size).query(Orders.Summary.class).list();
    }

    private UUID owner(UUID id) {
        return db.sql("SELECT account_id FROM orders WHERE id = ?").param(id).query(UUID.class)
                .optional().orElseThrow(() -> Orders.notFound("Order not found."));
    }

    Orders.Order detail(UUID id) {
        return orders.detail(owner(id), id);
    }

    @Transactional
    public Orders.Order dispatch(UUID actor, UUID id) {
        var order = orders.header(owner(id), id, true);
        if (order.state().equals("SHIPPED")) return orders.detail(order.accountId(), id);
        require(order, "PAID");
        // Synthetic tracking number, stable across retries and unique to the order.
        db.sql("INSERT INTO shipments(order_id, tracking_code, shipped_at) VALUES (?, ?, clock_timestamp())")
                .params(id, "DEMO-" + id).update();
        transition(order, "SHIPPED", "ORDER_SHIPPED", actor);
        return orders.detail(order.accountId(), id);
    }

    @Transactional
    public Orders.Order deliver(UUID actor, UUID id) {
        var order = orders.header(owner(id), id, true);
        if (order.state().equals("DELIVERED")) return orders.detail(order.accountId(), id);
        require(order, "SHIPPED");
        db.sql("UPDATE shipments SET delivered_at = clock_timestamp() WHERE order_id = ?").param(id).update();
        transition(order, "DELIVERED", "ORDER_DELIVERED", actor);
        return orders.detail(order.accountId(), id);
    }

    @Transactional
    public Orders.Order requestReturn(UUID owner, UUID id) {
        var order = orders.header(owner, id, true);
        if (order.state().equals("RETURN_REQUESTED")) return orders.detail(owner, id);
        require(order, "DELIVERED");
        transition(order, "RETURN_REQUESTED", "RETURN_REQUESTED", owner);
        return orders.detail(owner, id);
    }

    @Transactional
    public Orders.Order receiveReturn(UUID actor, UUID id) {
        var order = orders.header(owner(id), id, true);
        if (order.state().equals("REFUNDED") && db.sql("""
                SELECT EXISTS (SELECT 1 FROM shipments WHERE order_id = ? AND returned_at IS NOT NULL)
                """).param(id).query(Boolean.class).single()) return orders.detail(order.accountId(), id);
        require(order, "RETURN_REQUESTED");
        db.sql("UPDATE shipments SET returned_at = clock_timestamp() WHERE order_id = ?").param(id).update();
        orders.append(id, "RETURN_RECEIVED", actor);
        payments.refundLocked(order, actor);
        return orders.detail(order.accountId(), id);
    }

    private void require(Orders.Header order, String state) {
        if (!order.state().equals(state)) throw Orders.conflict("Action is not valid for the current order state.");
    }

    private void transition(Orders.Header order, String state, String event, UUID actor) {
        db.sql("UPDATE orders SET state = ? WHERE id = ?").params(state, order.id()).update();
        orders.append(order.id(), event, actor);
    }
}
