package io.github.mohith027.orderflow.order;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import io.github.mohith027.orderflow.cart.Carts;
import io.github.mohith027.orderflow.inventory.Reservations;
import io.github.mohith027.orderflow.observability.OrderTrace;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("postgres")
public class Orders {
    private final JdbcClient db;
    private final Carts carts;
    private final Reservations reservations;

    Orders(JdbcClient db, Carts carts, Reservations reservations) {
        this.db = db;
        this.carts = carts;
        this.reservations = reservations;
    }

    public record Address(String recipient, String street, String city, String region, String pin) {}
    public record Line(String sku, String name, int quantity, long unitPricePaise) {}
    public record Event(String eventType, OffsetDateTime occurredAt) {}
    public record Shipment(String trackingCode, OffsetDateTime shippedAt, OffsetDateTime deliveredAt, OffsetDateTime returnedAt) {}
    public record Summary(UUID id, String state, long subtotalPaise, OffsetDateTime createdAt) {}
    public record Order(UUID id, String state, long subtotalPaise, OffsetDateTime createdAt,
                        OffsetDateTime expiresAt, Address address, List<Line> items, List<Event> events, String paymentState, Shipment shipment) {}
    record Existing(UUID id, long cartVersion, UUID addressId) {}
    record Header(UUID id, UUID accountId, UUID reservationId, String state, long subtotalPaise,
                  OffsetDateTime createdAt, OffsetDateTime expiresAt) {}

    @Transactional
    public Order place(UUID owner, UUID key, long cartVersion, UUID addressId) {
        // Serialize order placement for a customer, including concurrent replays.
        // NO KEY UPDATE is compatible with foreign-key checks on the account.
        db.sql("SELECT id FROM accounts WHERE id = ? FOR NO KEY UPDATE")
                .param(owner).query(UUID.class).single();
        var existing = db.sql("""
                SELECT id, cart_version, address_id FROM orders WHERE account_id = ? AND idempotency_key = ?
                """).params(owner, key).query(Existing.class).optional();
        if (existing.isPresent()) {
            var previous = existing.get();
            if (previous.cartVersion() != cartVersion || !previous.addressId().equals(addressId)) {
                throw conflict("Idempotency key already used for a different request.");
            }
            return detail(owner, previous.id());
        }
        var address = db.sql("""
                SELECT recipient, street, city, region, pin FROM addresses WHERE id = ? AND account_id = ?
                """).params(addressId, owner).query(Address.class).optional()
                .orElseThrow(() -> notFound("Address not found."));
        var cart = carts.forCheckout(owner, cartVersion);
        var quantities = cart.items().stream().collect(Collectors.toMap(Carts.Line::sku, Carts.Line::quantity));
        UUID reservation = reservations.hold(owner, quantities);
        UUID id = UUID.randomUUID();
        db.sql("""
                INSERT INTO orders(id, account_id, idempotency_key, cart_version, address_id, reservation_id,
                    subtotal_paise, recipient, street, city, region, pin)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """).params(id, owner, key, cartVersion, addressId, reservation, cart.subtotalPaise(),
                address.recipient(), address.street(), address.city(), address.region(), address.pin()).update();
        for (var line : cart.items()) {
            db.sql("""
                    INSERT INTO order_lines(order_id, sku, name, quantity, unit_price_paise)
                    VALUES (?, ?, ?, ?, ?)
                    """).params(id, line.sku(), line.name(), line.quantity(), line.unitPricePaise()).update();
        }
        append(id, "ORDER_PLACED", owner);
        carts.replace(owner, cartVersion, List.of());
        return detail(owner, id);
    }

    @Transactional(readOnly = true)
    public List<Summary> history(UUID owner, int page, int size) {
        return db.sql("""
                SELECT id, state, subtotal_paise, created_at FROM orders WHERE account_id = ?
                ORDER BY created_at DESC, id LIMIT ? OFFSET ?
                """).params(owner, size, (long) page * size).query(Summary.class).list();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Order detail(UUID owner, UUID id) {
        Header h = header(owner, id, false);
        var address = db.sql("SELECT recipient, street, city, region, pin FROM orders WHERE id = ?")
                .param(id).query(Address.class).single();
        var lines = db.sql("""
                SELECT sku, name, quantity, unit_price_paise FROM order_lines WHERE order_id = ? ORDER BY sku COLLATE "C"
                """).param(id).query(Line.class).list();
        var events = db.sql("""
                SELECT event_type, occurred_at FROM order_events WHERE order_id = ? ORDER BY id
                """).param(id).query(Event.class).list();
        String paymentState = db.sql("SELECT state FROM simulated_payments WHERE order_id = ?")
                .param(id).query(String.class).optional().orElse("NOT_STARTED");
        var shipment = db.sql("SELECT tracking_code, shipped_at, delivered_at, returned_at FROM shipments WHERE order_id = ?")
                .param(id).query(Shipment.class).optional().orElse(null);
        return new Order(id, h.state(), h.subtotalPaise(), h.createdAt(), h.expiresAt(), address, lines, events, paymentState, shipment);
    }

    Header header(UUID owner, UUID id, boolean lock) {
        return db.sql("""
                SELECT o.id, o.account_id, o.reservation_id, o.state, o.subtotal_paise, o.created_at, r.expires_at
                FROM orders o JOIN reservations r ON r.id = o.reservation_id
                WHERE o.id = ? AND o.account_id = ?
                """ + (lock ? " FOR UPDATE OF o" : "")).params(id, owner).query(Header.class).optional()
                .orElseThrow(() -> notFound("Order not found."));
    }

    void append(UUID id, String type) {
        append(id, type, null);
    }

    void append(UUID id, String type, UUID actor) {
        db.sql("INSERT INTO order_events(order_id, event_type, actor_id, trace_parent) VALUES (?, ?, ?, ?)")
                .params(id, type, actor, OrderTrace.currentTraceParent()).update();
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
