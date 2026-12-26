package io.github.mohith027.orderflow.events;

import java.io.IOException;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "orderflow.expiry.enabled=false")
class OutboxTests extends EventApiSupport {
    @Autowired Outbox outbox;
    @Autowired Notifications notifications;
    @Autowired TransactionTemplate transactions;

    @Test
    void eventAndOutboxRollbackTogether() {
        assertThat(count("order_outbox", eventId)).isOne();
        Long rolledBack = transactions.execute(status -> {
            long id = append("ORDER_SHIPPED");
            assertThat(count("order_outbox", id)).isOne();
            status.setRollbackOnly();
            return id;
        });
        assertThat(count("order_outbox", rolledBack)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from order_events where id=?", Long.class, rolledBack)).isZero();
    }

    @Test
    void brokerFailureBacksOffThenDeadLettersAndOperatorCanReplay() throws Exception {
        for (int i = 1; i <= 5; i++) {
            assertThat(outbox.publishOne(event -> {
                assertThat(event.eventId()).isEqualTo(eventId);
                throw new IOException("synthetic broker outage");
            })).isFalse();
            assertThat(jdbc.queryForMap("select status, attempts, last_error from order_outbox where event_id=?", eventId))
                    .containsEntry("attempts", i).containsEntry("status", i == 5 ? "DEAD" : "PENDING")
                    .containsEntry("last_error", "IOException");
            assertThat(outbox.publishOne(event -> { throw new AssertionError("backoff/DEAD was ignored"); })).isFalse();
            jdbc.update("update order_outbox set available_at=clock_timestamp() where event_id=?", eventId);
        }
        String endpoint = "/api/v1/admin/outbox/" + eventId + "/retry";
        mvc.perform(put(endpoint).header("Authorization", token)).andExpect(status().isForbidden());
        jdbc.update("update accounts set role='ADMIN' where id=?", otherOwner);
        mvc.perform(get("/api/v1/admin/outbox/dead").header("Authorization", otherToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].eventId").value(eventId));
        mvc.perform(put(endpoint).header("Authorization", otherToken)).andExpect(status().isNoContent());
        assertThat(outbox.publishOne(event -> assertThat(event.eventId()).isEqualTo(eventId))).isTrue();
        assertThat(jdbc.queryForMap("select status, attempts from order_outbox where event_id=?", eventId))
                .containsEntry("status", "PUBLISHED").containsEntry("attempts", 0);
        mvc.perform(put(endpoint).header("Authorization", otherToken)).andExpect(status().isConflict());
    }

    @Test
    void duplicateNotificationsArePrivateAndOptOutIsHonoured() throws Exception {
        assertThatThrownBy(() -> notifications.receive(UUID.randomUUID(), eventId)).isInstanceOf(IllegalArgumentException.class);
        notifications.receive(orderId, eventId);
        notifications.receive(orderId, eventId);
        assertThat(count("order_event_receipts", eventId)).isOne();
        assertThat(count("local_notifications", eventId)).isOne();
        mvc.perform(get("/api/v1/me/notifications").header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderId").value(orderId.toString()))
                .andExpect(jsonPath("$[0].eventType").value("PAYMENT_CAPTURED"));
        mvc.perform(get("/api/v1/me/notifications").header("Authorization", otherToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        jdbc.update("update accounts set order_updates=false where id=?", owner);
        long next = append("ORDER_SHIPPED");
        notifications.receive(orderId, next);
        assertThat(count("order_event_receipts", next)).isOne();
        assertThat(count("local_notifications", next)).isZero();
    }
}
