package io.github.mohith027.orderflow.order;

import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;
import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "orderflow.expiry.enabled=false")
class OrderApiTests extends PostgresApiSupport {
    static final String PATH = "/api/v1/me/orders";
    static final String SKU = "ORDER-DEMO";
    private final String email = UUID.randomUUID() + "@example.test";
    private final String otherEmail = UUID.randomUUID() + "@example.test";
    private String token, otherToken;
    private UUID owner, otherOwner, address, otherAddress;
    @Autowired Orders orders;
    @Autowired Payments payments;

    @BeforeEach
    void seed() throws Exception {
        jdbc.update("insert into products(sku,name,unit_price_paise) values (?, 'Demo', 1000)", SKU);
        jdbc.update("insert into inventory(sku,on_hand) values (?, 3)", SKU);
        token = register(email);
        otherToken = register(otherEmail);
        owner = account(email);
        otherOwner = account(otherEmail);
        address = createAddress(token);
        otherAddress = createAddress(otherToken);
        saveCart(token, 0, 2).andExpect(status().isOk());
        saveCart(otherToken, 0, 2).andExpect(status().isOk());
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from orders where account_id in (?,?)", owner, otherOwner);
        jdbc.update("delete from reservations where account_id in (?,?)", owner, otherOwner);
        jdbc.update("delete from accounts where id in (?,?)", owner, otherOwner);
        jdbc.update("delete from products where sku = ?", SKU);
    }

    @Test
    void retriesReturnSameSnapshotAndOrdersArePrivate() throws Exception {
        UUID key = UUID.randomUUID();
        place(token, key, 1, otherAddress).andExpect(status().isNotFound());
        String body = place(token, key, 1, address).andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotalPaise").value(2000))
                .andExpect(jsonPath("$.state").value("AWAITING_PAYMENT"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");
        assertThat(jdbc.queryForObject("""
                select count(*) from order_outbox x join order_events e on e.id=x.event_id where e.order_id=?
                """, Long.class, UUID.fromString(id))).isOne();
        assertThat(jdbc.queryForObject("select reserved from inventory where sku=?", Integer.class, SKU)).isEqualTo(2);
        jdbc.update("update products set unit_price_paise = 1500 where sku = ?", SKU);
        jdbc.update("delete from addresses where id=?", address);
        place(token, key, 1, address).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id)).andExpect(jsonPath("$.items[0].unitPricePaise").value(1000))
                .andExpect(jsonPath("$.address.city").value("Demo City"))
                .andExpect(jsonPath("$.events.length()").value(1));
        place(token, key, 2, address).andExpect(status().isConflict());
        mvc.perform(get(PATH + "/" + id).header("Authorization", otherToken)).andExpect(status().isNotFound());
        mvc.perform(get(PATH).header("Authorization", otherToken)).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get(PATH).header("Authorization", token)).andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(get("/api/v1/me/cart").header("Authorization", token)).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void shortageAndRepricingRollBackWithoutClearingCart() throws Exception {
        place(token, UUID.randomUUID(), 1, address).andExpect(status().isOk());
        place(otherToken, UUID.randomUUID(), 1, otherAddress).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("select count(*) from orders where account_id=?", Long.class, otherOwner)).isZero();
        mvc.perform(get("/api/v1/me/cart").header("Authorization", otherToken)).andExpect(jsonPath("$.items[0].quantity").value(2));
        jdbc.update("update products set unit_price_paise=1500 where sku=?", SKU);
        place(otherToken, UUID.randomUUID(), 1, otherAddress).andExpect(status().isConflict());
    }

    @Test
    void concurrentReplaysReserveOnlyOnce() throws Exception {
        UUID key = UUID.randomUUID();
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); return orders.place(owner, key, 1, address); });
            var b = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); return orders.place(owner, key, 1, address); });
            assertThat(a.get(10, TimeUnit.SECONDS).id()).isEqualTo(b.get(10, TimeUnit.SECONDS).id());
        }
        assertThat(jdbc.queryForObject("select reserved from inventory where sku=?", Integer.class, SKU)).isEqualTo(2);
    }

    @Test
    void captureAndRefundAreIdempotentAndOwnerScoped() throws Exception {
        UUID id = orderId();
        payment(otherToken, id, "/payment", "SUCCESS").andExpect(status().isNotFound());
        payment(token, id, "/payment", "SUCCESS").andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentState").value("CAPTURED"))
                .andExpect(jsonPath("$.amountPaise").value(2000));
        payment(token, id, "/payment", "SUCCESS").andExpect(status().isOk())
                .andExpect(jsonPath("$.orderState").value("PAID"));
        payment(token, id, "/payment/completion", "SUCCESS").andExpect(status().isOk());
        payment(token, id, "/payment/completion", "REJECTED").andExpect(status().isConflict());
        assertStock(1, 0);
        mvc.perform(put(PATH + "/" + id + "/refund").header("Authorization", otherToken))
                .andExpect(status().isNotFound());
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(PATH + "/" + id + "/refund").header("Authorization", token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.orderState").value("REFUNDED"));
        }
        assertStock(3, 0);
        mvc.perform(get(PATH + "/" + id).header("Authorization", token))
                .andExpect(jsonPath("$.events.length()").value(3));
    }

    @Test
    void rejectedPaymentReleasesStockOnlyOnce() throws Exception {
        UUID id = orderId();
        for (int i = 0; i < 2; i++) {
            payment(token, id, "/payment", "REJECTED").andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderState").value("PAYMENT_FAILED"));
        }
        assertStock(3, 0);
        payment(token, id, "/payment", "SUCCESS").andExpect(status().isConflict());
    }

    @Test
    void timeoutCanResolveBeforeDeadline() throws Exception {
        UUID id = orderId();
        payment(token, id, "/payment", "TIMEOUT").andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentState").value("PENDING"));
        assertStock(3, 2);
        payment(token, id, "/payment/completion", "SUCCESS").andExpect(status().isOk())
                .andExpect(jsonPath("$.orderState").value("PAID"));
        assertStock(1, 0);
    }

    @Test
    void abandonedHoldExpiresAndLateCaptureIsCompensated() throws Exception {
        UUID id = orderId();
        payment(token, id, "/payment", "TIMEOUT").andExpect(status().isOk());
        jdbc.update("""
                update reservations set expires_at = now() - interval '1 second'
                where id = (select reservation_id from orders where id = ?)
                """, id);
        assertThat(payments.expireOne()).isTrue();
        assertThat(payments.expireOne()).isFalse();
        assertStock(3, 0);
        for (int i = 0; i < 2; i++) {
            payment(token, id, "/payment/completion", "SUCCESS").andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderState").value("EXPIRED"))
                    .andExpect(jsonPath("$.paymentState").value("REFUNDED"));
        }
        assertStock(3, 0);
        mvc.perform(get(PATH + "/" + id).header("Authorization", token))
                .andExpect(jsonPath("$.events.length()").value(4));
    }

    @Test
    void cancellationWithLateCaptureDoesNotReopenOrRestockTwice() throws Exception {
        UUID id = orderId();
        payment(token, id, "/payment", "TIMEOUT").andExpect(status().isOk());
        mvc.perform(put(PATH + "/" + id + "/cancel").header("Authorization", otherToken)).andExpect(status().isNotFound());
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(PATH + "/" + id + "/cancel").header("Authorization", token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.orderState").value("CANCELLED"));
            payment(token, id, "/payment/completion", "SUCCESS").andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderState").value("CANCELLED"))
                    .andExpect(jsonPath("$.paymentState").value("REFUNDED"));
        }
        assertStock(3, 0);
    }

    @Test
    void onlyOperatorCanDispatchAndReturnRestocksExactlyOnce() throws Exception {
        UUID id = orderId();
        String adminPath = "/api/v1/admin/orders/" + id;
        // Existing test account role is changed only in this disposable database.
        jdbc.update("update accounts set role='ADMIN' where id=?", otherOwner);
        mvc.perform(get("/api/v1/admin/orders").header("Authorization", otherToken)).andExpect(status().isOk());
        mvc.perform(get(adminPath)).andExpect(status().isUnauthorized());
        mvc.perform(put(adminPath + "/dispatch").header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(put(adminPath + "/dispatch").header("Authorization", otherToken)).andExpect(status().isConflict());
        payment(token, id, "/payment", "SUCCESS").andExpect(status().isOk());
        mvc.perform(put(adminPath + "/deliver").header("Authorization", otherToken)).andExpect(status().isConflict());
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(adminPath + "/dispatch").header("Authorization", otherToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.shipment.trackingCode").value("DEMO-" + id));
        }
        mvc.perform(put(PATH + "/" + id + "/refund").header("Authorization", token)).andExpect(status().isConflict());
        mvc.perform(put(PATH + "/" + id + "/return").header("Authorization", token)).andExpect(status().isConflict());
        mvc.perform(put(adminPath + "/deliver").header("Authorization", otherToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("DELIVERED"));
        mvc.perform(put(adminPath + "/receive-return").header("Authorization", otherToken)).andExpect(status().isConflict());
        mvc.perform(put(PATH + "/" + id + "/return").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("RETURN_REQUESTED"));
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(adminPath + "/receive-return").header("Authorization", otherToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("REFUNDED"))
                    .andExpect(jsonPath("$.shipment.returnedAt").isNotEmpty())
                    .andExpect(jsonPath("$.paymentState").value("REFUNDED"));
        }
        assertStock(3, 0);
        assertThat(jdbc.queryForObject("select actor_id from order_events where order_id=? and event_type='RETURN_RECEIVED'",
                UUID.class, id)).isEqualTo(otherOwner);
        mvc.perform(get(PATH + "/" + id).header("Authorization", token))
                .andExpect(jsonPath("$.events.length()").value(7));
    }

    private UUID orderId() throws Exception {
        String body = place(token, UUID.randomUUID(), 1, address).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private ResultActions payment(String auth, UUID id, String path, String outcome) throws Exception {
        return mvc.perform(put(PATH + "/" + id + path).header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"%s\"}".formatted(outcome)));
    }

    private void assertStock(int onHand, int reserved) {
        assertThat(jdbc.queryForMap("select on_hand, reserved from inventory where sku=?", SKU))
                .containsEntry("on_hand", onHand).containsEntry("reserved", reserved);
    }

    private String register(String email) throws Exception {
        String password = UUID.randomUUID().toString();
        credentials("/accounts", email, password).andExpect(status().isCreated());
        return login(email, password);
    }

    private UUID account(String email) {
        return jdbc.queryForObject("select id from accounts where email=?", UUID.class, email);
    }

    private UUID createAddress(String token) throws Exception {
        String body = mvc.perform(post("/api/v1/me/addresses").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"recipient":"Demo","street":"1 Example Lane","city":"Demo City","region":"Demo","pin":"500001"}
                """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private ResultActions place(String auth, UUID key, long version, UUID destination) throws Exception {
        return mvc.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content("""
                {"idempotencyKey":"%s","cartVersion":%d,"addressId":"%s"}
                """.formatted(key, version, destination)));
    }

    private ResultActions saveCart(String auth, long version, int quantity) throws Exception {
        return mvc.perform(put("/api/v1/me/cart").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"version":%d,"items":[{"sku":"%s","quantity":%d,"expectedUnitPricePaise":1000}]}
                """.formatted(version, SKU, quantity)));
    }
}
