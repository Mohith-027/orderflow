package io.github.mohith027.orderflow.cart;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CartApiTests extends PostgresApiSupport {
    private static final String CART = "/api/v1/me/cart";
    private static final String ITEM = """
            {"sku":"CART-DEMO","quantity":2,"expectedUnitPricePaise":1100}
            """;
    private final String email = UUID.randomUUID() + "@example.test";
    private String token;
    private UUID owner;
    @Autowired Carts carts;
    @Autowired TransactionTemplate transaction;

    @BeforeEach
    void seed() throws Exception {
        jdbc.update("insert into products(sku, name, unit_price_paise) values ('CART-DEMO', 'Demo', 1100)");
        String password = UUID.randomUUID().toString();
        credentials("/accounts", email, password).andExpect(status().isCreated());
        token = login(email, password);
        String account = mvc.perform(get("/api/v1/me").header("Authorization", token))
                .andReturn().getResponse().getContentAsString();
        owner = UUID.fromString(JsonPath.read(account, "$.id"));
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from accounts where email in (?, ?)", email, "other-" + email);
        jdbc.update("delete from products where sku = 'CART-DEMO'");
    }

    @Test
    void replacesOnlyTheOwnersCartAndRejectsStaleOrInvalidWrites() throws Exception {
        mvc.perform(get(CART)).andExpect(status().isUnauthorized());
        replace(0, ITEM + "," + ITEM).andExpect(status().isBadRequest());
        replace(0, ITEM.replace(":2,", ":100,")).andExpect(status().isBadRequest());
        replace(0, ITEM).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.subtotalPaise").value(2200));
        replace(0, "").andExpect(status().isConflict());
        replace(1, ITEM.replace("1100", "1")).andExpect(status().isConflict());
        replace(1, ITEM + "," + ITEM.replace("CART-DEMO", "ZZ-MISSING")).andExpect(status().isConflict());
        read(token).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.version").value(1));
        String password = UUID.randomUUID().toString();
        credentials("/accounts", "other-" + email, password).andExpect(status().isCreated());
        read(login("other-" + email, password)).andExpect(jsonPath("$.items").isEmpty());
        replace(1, "").andExpect(status().isOk()).andExpect(jsonPath("$.subtotalPaise").value(0));
        rejectCheckout(2);
    }

    @Test
    void checkoutRequiresFreshPricesAndAnUnexpiredCart() throws Exception {
        replace(0, ITEM).andExpect(status().isOk());
        rejectCheckout(0);
        Carts.Cart current = transaction.execute(tx -> carts.forCheckout(owner, 1));
        assertThat(current.subtotalPaise()).isEqualTo(2200);
        jdbc.update("update products set unit_price_paise = 1200 where sku = 'CART-DEMO'");
        read(token).andExpect(jsonPath("$.items[0].priceChanged").value(true))
                .andExpect(jsonPath("$.subtotalPaise").value(2400));
        rejectCheckout(1);
        replace(1, ITEM.replace("1100", "1200")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].priceChanged").value(false));
        jdbc.update("update carts set expires_at = now() - interval '1 second' where account_id = ?", owner);
        rejectCheckout(2);
        read(token).andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.items").isEmpty());
        replace(2, ITEM).andExpect(status().isConflict());
        replace(0, ITEM.replace("1100", "1200")).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3));
    }

    private ResultActions read(String auth) throws Exception {
        return mvc.perform(get(CART).header("Authorization", auth)).andExpect(status().isOk());
    }

    private ResultActions replace(long version, String lines) throws Exception {
        return mvc.perform(put(CART).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":%d,\"items\":[%s]}".formatted(version, lines)));
    }

    private void rejectCheckout(long version) {
        assertThatThrownBy(() -> transaction.execute(tx -> carts.forCheckout(owner, version)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }
}
