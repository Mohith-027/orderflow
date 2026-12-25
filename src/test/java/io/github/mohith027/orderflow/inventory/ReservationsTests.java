package io.github.mohith027.orderflow.inventory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "orderflow.expiry.enabled=false")
class ReservationsTests extends PostgresApiSupport {
    private static final String SKU = "HOLD-DEMO";
    private static final String STOCK = "/api/v1/admin/inventory/" + SKU;
    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    @Autowired Reservations reservations;

    @BeforeEach
    void seed() {
        for (UUID id : new UUID[]{owner, other}) {
            jdbc.update("insert into accounts(id, email, password_hash) values (?, ?, ?)",
                    id, id + "@example.test", "disabled");
        }
        jdbc.update("insert into products(sku, name, unit_price_paise) values (?, 'Demo', 100)", SKU);
        jdbc.update("insert into inventory(sku, on_hand) values (?, 1)", SKU);
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from reservations where account_id in (?, ?)", owner, other);
        jdbc.update("delete from accounts where id in (?, ?)", owner, other);
        jdbc.update("delete from products where sku = ?", SKU);
    }

    @Test
    void twoTransactionsCompeteForTheLastUnit() throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> tryHold(owner, barrier));
            var second = workers.submit(() -> tryHold(other, barrier));
            assertThat(first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS)).isEqualTo(1);
        }
        assertStock(1, 1);
        assertThat(jdbc.queryForObject("select count(*) from reservations where account_id in (?, ?)",
                Integer.class, owner, other)).isEqualTo(1);
    }

    private int tryHold(UUID user, CyclicBarrier barrier) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        try {
            reservations.hold(user, Map.of(SKU, 1));
            return 1;
        } catch (ResponseStatusException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            return 0;
        }
    }

    @Test
    void shortageRollsBackAllLinesAndReleaseIsOwnerScopedAndFinal() {
        assertThatThrownBy(() -> reservations.hold(owner, Map.of(SKU, 1, "ZZ-MISSING", 1)))
                .isInstanceOf(ResponseStatusException.class);
        assertStock(1, 0);
        UUID id = reservations.hold(owner, Map.of(SKU, 1));
        assertThat(reservations.release(other, id)).isFalse();
        assertThat(reservations.consume(other, id)).isFalse();
        assertStock(1, 1);
        assertThat(reservations.release(owner, id)).isTrue();
        assertThat(reservations.release(owner, id)).isFalse();
        assertThat(reservations.consume(owner, id)).isFalse();
        assertStock(1, 0);
    }

    @Test
    void expiryReturnsStockAndASaleCannotBeReversedByALateRelease() {
        UUID id = reservations.hold(owner, Map.of(SKU, 1));
        assertThat(reservations.expireOne()).isFalse();
        jdbc.update("update reservations set expires_at = now() - interval '1 second' where id = ?", id);
        assertThat(reservations.consume(owner, id)).isFalse();
        assertThat(reservations.expireOne()).isTrue();
        assertThat(reservations.expireOne()).isFalse();
        assertStock(1, 0);
        UUID next = reservations.hold(other, Map.of(SKU, 1));
        assertThat(reservations.consume(other, next)).isTrue();
        assertThat(reservations.consume(other, next)).isFalse();
        assertThat(reservations.release(other, next)).isFalse();
        assertStock(0, 0);
    }

    @Test
    void inventoryEditsRequireCurrentAdminAndCannotRemoveHeldUnits() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        credentials("/accounts", email, password).andExpect(status().isCreated());
        try {
            String auth = login(email, password);
            mvc.perform(get(STOCK)).andExpect(status().isUnauthorized());
            mvc.perform(get(STOCK).header("Authorization", auth)).andExpect(status().isForbidden());
            jdbc.update("update accounts set role = 'ADMIN' where email = ?", email);
            reservations.hold(owner, Map.of(SKU, 1));
            mvc.perform(get(STOCK).header("Authorization", auth)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.reserved").value(1)).andExpect(jsonPath("$.version").value(1));
            adjust(auth, 2, 0).andExpect(status().isConflict());
            adjust(auth, 0, 1).andExpect(status().isConflict());
            adjust(auth, -1, 1).andExpect(status().isBadRequest());
            adjust(auth, 5, 1).andExpect(status().isOk()).andExpect(jsonPath("$.available").value(4))
                    .andExpect(jsonPath("$.version").value(2));
        } finally {
            jdbc.update("delete from accounts where email = ?", email);
        }
    }

    private org.springframework.test.web.servlet.ResultActions adjust(String token, int units, int version)
            throws Exception {
        return mvc.perform(put(STOCK).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"onHand\":%d,\"version\":%d}".formatted(units, version)));
    }

    private void assertStock(int onHand, int reserved) {
        assertThat(jdbc.queryForMap("select on_hand, reserved from inventory where sku = ?", SKU))
                .containsEntry("on_hand", onHand).containsEntry("reserved", reserved);
    }
}
