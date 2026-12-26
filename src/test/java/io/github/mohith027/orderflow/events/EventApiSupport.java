package io.github.mohith027.orderflow.events;

import java.util.UUID;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

abstract class EventApiSupport extends PostgresApiSupport {
    final UUID orderId = UUID.randomUUID();
    final UUID reservationId = UUID.randomUUID();
    UUID owner, otherOwner;
    String token, otherToken;
    long eventId;

    @BeforeEach
    void seedOrder() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String other = UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        for (String address : new String[]{email, other}) {
            credentials("/accounts", address, password).andExpect(status().isCreated());
        }
        token = login(email, password);
        otherToken = login(other, password);
        owner = jdbc.queryForObject("select id from accounts where email=?", UUID.class, email);
        otherOwner = jdbc.queryForObject("select id from accounts where email=?", UUID.class, other);
        jdbc.update("insert into reservations(id,account_id,state) values (?,?,'CONSUMED')", reservationId, owner);
        jdbc.update("""
                insert into orders(id,account_id,idempotency_key,cart_version,address_id,reservation_id,state,
                    subtotal_paise,recipient,street,city,region,pin)
                values (?,?,?,1,?,?,'PAID',1000,'Demo','1 Example Lane','Demo City','Demo','500001')
                """, orderId, owner, UUID.randomUUID(), UUID.randomUUID(), reservationId);
        eventId = append("PAYMENT_CAPTURED");
    }

    long append(String type) {
        return jdbc.queryForObject("insert into order_events(order_id,event_type) values (?,?) returning id",
                Long.class, orderId, type);
    }

    @AfterEach
    void clearOrder() {
        jdbc.update("delete from orders where id=?", orderId);
        jdbc.update("delete from reservations where id=?", reservationId);
        jdbc.update("delete from accounts where id in (?,?)", owner, otherOwner);
    }

    long count(String table, long event) {
        // Only fixed table names from these tests are passed to this helper.
        return jdbc.queryForObject("select count(*) from " + table + " where event_id=?", Long.class, event);
    }
}
