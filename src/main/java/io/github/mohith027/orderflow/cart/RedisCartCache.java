package io.github.mohith027.orderflow.cart;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import tools.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
@Profile("postgres")
@ConditionalOnProperty(name = "orderflow.cart-cache.enabled", havingValue = "true")
class RedisCartCache {
    private static final Duration TTL = Duration.ofMinutes(2);
    private static final Duration LEASE = Duration.ofSeconds(3);
    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>("""
            if redis.call('get', KEYS[1]) == ARGV[1] then
                return redis.call('del', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    RedisCartCache(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    Carts.Cart load(UUID owner, long version, String fingerprint, Supplier<Carts.Cart> database) {
        String key = "orderflow:cart:v1:" + owner + ":" + version + ":" + fingerprint;
        String lock = key + ":lock";
        String token = UUID.randomUUID().toString();

        try {
            String cached = redis.opsForValue().get(key);
            if (cached != null) {
                try {
                    Carts.Cart cart = json.readValue(cached, Carts.Cart.class);
                    if (cart != null && cart.version() == version && cart.items() != null) return cart;
                } catch (RuntimeException badEntry) {
                    // A malformed old entry is overwritten after a successful database read.
                }
            }
        } catch (RuntimeException unavailable) {
            return database.get();
        }

        boolean acquired;
        try {
            acquired = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lock, token, LEASE));
        } catch (RuntimeException unavailable) {
            return database.get();
        }
        if (!acquired) return database.get(); // Never block checkout on a cache lease.

        try {
            Carts.Cart current = database.get();
            try {
                redis.opsForValue().set(key, json.writeValueAsString(current), TTL);
            } catch (RuntimeException unavailable) {
                // PostgreSQL remains authoritative, so an optional cache failure is harmless.
            }
            return current;
        } finally {
            try {
                redis.execute(UNLOCK, List.of(lock), token);
            } catch (RuntimeException unavailable) {
                // The bounded lease expires even when Redis is unreachable.
            }
        }
    }
}
