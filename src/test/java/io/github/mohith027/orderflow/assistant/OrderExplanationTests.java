package io.github.mohith027.orderflow.assistant;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderExplanationTests extends PostgresApiSupport {
    private final UUID orderId = UUID.randomUUID();
    private final UUID reservation = UUID.randomUUID();
    private final String syntheticEmail = UUID.randomUUID() + "@example.test";
    private final String path = "/api/v1/me/orders/" + orderId;
    private String owner;

    @MockitoBean ChatModel model;

    @BeforeEach
    void seedOrder() throws Exception {
        String password = UUID.randomUUID().toString();
        String account = credentials("/accounts", syntheticEmail, password).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID ownerId = UUID.fromString(JsonPath.read(account, "$.id"));
        owner = login(syntheticEmail, password);
        jdbc.update("insert into reservations(id, account_id) values (?, ?)", reservation, ownerId);
        jdbc.update("""
                insert into orders(id, account_id, idempotency_key, cart_version, address_id, reservation_id,
                    subtotal_paise, recipient, street, city, region, pin)
                values (?, ?, ?, 1, ?, ?, 12500, 'Synthetic Customer', '1 Example Lane', 'Demo City', 'Demo', '500001')
                """, orderId, ownerId, UUID.randomUUID(), UUID.randomUUID(), reservation);
        jdbc.update("insert into order_events(order_id, event_type) values (?, 'ORDER_PLACED'), (?, 'PAYMENT_TIMEOUT')",
                orderId, orderId);
    }

    @AfterEach
    void removeOrder() {
        jdbc.update("delete from orders where id=?", orderId);
        jdbc.update("delete from reservations where id=?", reservation);
        jdbc.update("delete from accounts where email=?", syntheticEmail);
    }

    @Test
    void usesOnlyOwnedOrderEventsAndOmitsIdentityAndAddressFromPrompt() throws Exception {
        given(model.call(any(SystemMessage.class), any(UserMessage.class))).willAnswer(call -> {
            assertThat(call.<UserMessage>getArgument(1).getText()).contains("PAYMENT_TIMEOUT", "AWAITING_PAYMENT")
                    .doesNotContain(syntheticEmail, orderId.toString(), "1 Example Lane", "Synthetic Customer");
            return "1";
        });
        mvc.perform(post(path + "/explanation").header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("The order is awaiting payment confirmation."))
                .andExpect(jsonPath("$.highlight").value("The initial payment response timed out."))
                .andExpect(jsonPath("$.evidence.eventType").value("PAYMENT_TIMEOUT"));
    }

    @Test
    void checksOwnershipBeforeCallingTheModel() throws Exception {
        mvc.perform(post(path + "/explanation").header("Authorization", customer())).andExpect(status().isNotFound());
        verifyNoInteractions(model);
    }

    @Test
    void overlooksInventedEvidenceAndKeepsTrackingAvailableDuringAnOutage() throws Exception {
        given(model.call(any(SystemMessage.class), any(UserMessage.class)))
                .willReturn("99").willThrow(new IllegalStateException("Synthetic outage"));
        mvc.perform(post(path + "/explanation").header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.evidence").doesNotExist());
        mvc.perform(post(path + "/explanation").header("Authorization", owner))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(get(path).header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.events[1].eventType").value("PAYMENT_TIMEOUT"));
    }
}
