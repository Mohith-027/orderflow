package io.github.mohith027.orderflow.cart;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("redis")
@TestPropertySource(properties = "orderflow.cart-cache.enabled=true")
class RedisCartTests extends PostgresApiSupport {
    private final UUID owner = UUID.randomUUID();
    private static final String SKU = "CACHE-DEMO";
    @Autowired StringRedisTemplate redis;
    @Autowired Carts carts;
    @Autowired ObjectMapper json;

    private String prefix() {
        return "orderflow:cart:v1:" + owner + ":";
    }

    @BeforeEach
    void seed() {
        jdbc.update("insert into accounts(id,email,password_hash) values (?,?,'disabled')", owner,
                owner + "@example.test");
        jdbc.update("insert into products(sku,name,unit_price_paise) values (?, 'Cache demo', 1000)", SKU);
        carts.replace(owner, 0, List.of(new Carts.Item(SKU, 2, 1000L)));
    }

    @AfterEach
    void clean() {
        var keys = redis.keys(prefix() + "*"); // Only isolated disposable test keys.
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
        jdbc.update("delete from accounts where id=?", owner);
        jdbc.update("delete from products where sku=?", SKU);
    }

    @Test
    void reusesCacheAndRecoversFromRepricingCorruptionAndExpiry() {
        assertThat(carts.read(owner).subtotalPaise()).isEqualTo(2000);
        var keys = redis.keys(prefix() + "*");
        assertThat(keys).hasSize(1);
        String oldKey = keys.iterator().next();
        assertThat(redis.getExpire(oldKey)).isPositive();
        assertThat(carts.read(owner).subtotalPaise()).isEqualTo(2000);
        // Old cache still exists, but new authoritative price produces a different key.
        jdbc.update("update products set unit_price_paise=1200 where sku=?", SKU);
        var changed = carts.read(owner);
        assertThat(changed.subtotalPaise()).isEqualTo(2400);
        assertThat(changed.items().getFirst().priceChanged()).isTrue();
        assertThat(redis.keys(prefix() + "*")).hasSize(2);
        String newest = redis.keys(prefix() + "*").stream().filter(k -> !k.equals(oldKey)).findFirst().orElseThrow();
        redis.opsForValue().set(newest, "bad-json", Duration.ofMinutes(1));
        assertThat(carts.read(owner)).isEqualTo(changed);
        assertThat(json.readValue(redis.opsForValue().get(newest), Carts.Cart.class)).isEqualTo(changed);
        jdbc.update("update carts set expires_at=now()-interval '1 second' where account_id=?", owner);
        assertThat(carts.read(owner).items()).isEmpty();
    }

    @Test
    void competingLeaseDoesNotBlockReadOrDeleteAnotherWorkersLock() {
        carts.read(owner);
        String key = redis.keys(prefix() + "*").iterator().next();
        redis.delete(key);
        redis.opsForValue().set(key + ":lock", "other-worker", Duration.ofSeconds(10));
        assertThat(carts.read(owner).subtotalPaise()).isEqualTo(2000);
        assertThat(redis.opsForValue().get(key + ":lock")).isEqualTo("other-worker");
        assertThat(redis.hasKey(key)).isFalse();
        redis.delete(key + ":lock");
        assertThat(carts.read(owner).subtotalPaise()).isEqualTo(2000);
        assertThat(redis.hasKey(key)).isTrue();
        assertThat(redis.hasKey(key + ":lock")).isFalse();
    }

    @Test
    void redisUnavailableFallsBackToDatabaseSupplier() {
        var broken = mock(StringRedisTemplate.class);
        when(broken.opsForValue()).thenThrow(new RedisConnectionFailureException("simulated outage"));
        var cache = new RedisCartCache(broken, json);
        var actual = carts.read(owner);
        assertThat(cache.load(owner, actual.version(), "outage", () -> actual)).isEqualTo(actual);
    }
}
