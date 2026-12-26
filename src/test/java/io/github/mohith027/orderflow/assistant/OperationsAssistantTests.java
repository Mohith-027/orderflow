package io.github.mohith027.orderflow.assistant;

import java.math.BigDecimal;
import java.util.UUID;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OperationsAssistantTests extends PostgresApiSupport {
    private static final String PATH = "/api/v1/admin/assistant/operations";

    @MockitoBean ChatModel model;
    @Autowired OperationsReport report;

    @Test
    void aCustomerCannotRequestAnOperatorSummary() throws Exception {
        mvc.perform(post(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(post(PATH).header("Authorization", customer())).andExpect(status().isForbidden());
        verifyNoInteractions(model);
    }

    @Test
    void usesDeterministicAggregatesAndRedactsCustomerIdentityFromModelInput() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        credentials("/accounts", email, password).andExpect(status().isCreated());
        UUID account = jdbc.queryForObject("select id from accounts where email=?", UUID.class, email);
        jdbc.update("update accounts set role='ADMIN' where id=?", account);
        String admin = login(email, password);

        var before = report.read(7);
        UUID reservationId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        try {
            jdbc.update("insert into reservations(id, account_id) values (?, ?)", reservationId, account);
            jdbc.update("""
                    insert into orders(id, account_id, idempotency_key, cart_version, address_id, reservation_id,
                        state, subtotal_paise, recipient, street, city, region, pin)
                    values (?, ?, ?, 1, ?, ?, 'REFUNDED', 12345, 'Synthetic Person', 'Example Lane', 'Demo', 'Demo', '500001')
                    """, orderId, account, UUID.randomUUID(), UUID.randomUUID(), reservationId);
            jdbc.update("""
                    insert into simulated_payments(order_id, requested_outcome, resolved_outcome, state, amount_paise)
                    values (?, 'SUCCESS', 'SUCCESS', 'REFUNDED', 12345)
                    """, orderId);

            given(model.call(any(SystemMessage.class), any(UserMessage.class))).willAnswer(call -> {
                assertThat(call.<UserMessage>getArgument(1).getText()).contains("grossPaise", "lowStockItems")
                        .doesNotContain(orderId.toString(), email, "Example Lane", account.toString());
                return "INVENTORY";
            });
            mvc.perform(post(PATH).param("days", "7").header("Authorization", admin)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.focus").value("INVENTORY"))
                    .andExpect(jsonPath("$.evidence.sales.ordersPlaced").value((int) before.sales().ordersPlaced() + 1))
                    .andExpect(jsonPath("$.evidence.sales.refundedPaise")
                            .value(before.sales().refundedPaise().add(BigDecimal.valueOf(12345)).intValueExact()));
            mvc.perform(post(PATH).param("days", "91").header("Authorization", admin)).andExpect(status().isBadRequest());
        } finally {
            jdbc.update("delete from orders where id=?", orderId);
            jdbc.update("delete from reservations where id=?", reservationId);
            jdbc.update("delete from accounts where id=?", account);
        }
    }
}
