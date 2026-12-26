package io.github.mohith027.orderflow.assistant;

import java.net.SocketTimeoutException;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShoppingAssistantTests extends PostgresApiSupport {
    private static final String PATH = "/api/v1/me/assistant/recommendations";

    @MockitoBean ChatModel model;

    @Test
    void onlyReturnsKnownAvailableProductsWithFreshPrices() throws Exception {
        jdbc.update("insert into products(sku, name, unit_price_paise) values ('AI-SOLD', 'Demo pen', 1000)");
        jdbc.update("insert into inventory(sku, on_hand) values ('AI-SOLD', 1)");
        try {
            given(model.call(any(SystemMessage.class), any(UserMessage.class))).willAnswer(call -> {
                assertThat(call.<UserMessage>getArgument(1).getText())
                        .contains("PEN-01", "AI-SOLD", "1575", "a pen under 50 rupees");
                jdbc.update("update products set unit_price_paise=1700 where sku='PEN-01'");
                jdbc.update("update inventory set reserved=1 where sku='AI-SOLD'");
                return "AI-SOLD\nFAKE-999\nPEN-01\nPEN-01";
            });

            recommend(customer(), "a pen under 50 rupees").andExpect(status().isOk())
                    .andExpect(jsonPath("$.products.length()").value(1))
                    .andExpect(jsonPath("$.products[0].sku").value("PEN-01"))
                    .andExpect(jsonPath("$.products[0].unitPricePaise").value(1700));
        } finally {
            jdbc.update("update products set unit_price_paise=1575 where sku='PEN-01'");
            jdbc.update("delete from products where sku='AI-SOLD'");
        }
    }

    @Test
    void rejectsAnonymousAndInvalidRequestsBeforeCallingTheModel() throws Exception {
        recommend(null, "a notebook").andExpect(status().isUnauthorized());
        recommend(customer(), " ").andExpect(status().isBadRequest());
        verifyNoInteractions(model);
    }

    @Test
    void aProviderTimeoutLeavesQuotesAvailableAndDoesNotExposeProviderDetails() throws Exception {
        given(model.call(any(SystemMessage.class), any(UserMessage.class)))
                .willThrow(new ResourceAccessException("Synthetic provider details", new SocketTimeoutException()));
        recommend(customer(), "a notebook").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("The assistant is temporarily unavailable."));
        mvc.perform(post("/api/v1/quotes").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"sku":"PEN-01","quantity":1}]}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.subtotalPaise").value(1575));
    }

    @Test
    void intentionallyEmptyModelResultIsAnEmptyRecommendation() throws Exception {
        given(model.call(any(SystemMessage.class), any(UserMessage.class))).willReturn("NONE");
        recommend(customer(), "a leather jacket").andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty());
    }

    private ResultActions recommend(String token, String question) throws Exception {
        var request = post(PATH).contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"%s\"}".formatted(question));
        if (token != null) request.header("Authorization", token);
        return mvc.perform(request);
    }
}
