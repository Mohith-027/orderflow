package io.github.mohith027.orderflow.cart;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("postgres")
public class Carts {
    private final JdbcClient db;
    private final ObjectProvider<RedisCartCache> cache;

    Carts(JdbcClient db, ObjectProvider<RedisCartCache> cache) {
        this.db = db;
        this.cache = cache;
    }

    public record Item(@NotNull @Pattern(regexp = "[A-Z0-9][A-Z0-9-]{0,31}") String sku,
                @Min(1) @Max(99) int quantity,
                @NotNull @Min(1) @Max(1_000_000_000_000L) Long expectedUnitPricePaise) {}

    public record Line(String sku, String name, int quantity, long unitPricePaise, boolean priceChanged) {}
    public record Cart(long version, List<Line> items, long subtotalPaise) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Cart read(UUID owner) {
        long version = db.sql("""
                SELECT version FROM carts WHERE account_id = ? AND expires_at > statement_timestamp()
                """).param(owner).query(Long.class).optional().orElse(0L);
        if (version == 0) return new Cart(0, List.of(), 0);
        var redis = cache.getIfAvailable();
        if (redis == null) return contents(owner, version, false);

        // A consistent snapshot includes all values that can change the response.
        // A price edit or cart write produces a new key even if the old cache entry survives.
        String fingerprint = db.sql("""
                SELECT encode(sha256(convert_to(coalesce(jsonb_agg(
                    jsonb_build_array(i.sku, i.quantity, i.accepted_price_paise, p.name, p.unit_price_paise)
                    ORDER BY i.sku COLLATE "C")::text, '[]'), 'UTF8')), 'hex')
                FROM cart_items i JOIN products p ON p.sku = i.sku WHERE i.account_id = ?
                """).param(owner).query(String.class).single();
        return redis.load(owner, version, fingerprint, () -> contents(owner, version, false));
    }

    @Transactional
    public Cart replace(UUID owner, long expectedVersion, List<Item> items) {
        var seen = new HashSet<String>();
        for (var item : items) {
            if (!seen.add(item.sku())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate cart SKU.");
            }
        }
        db.sql("INSERT INTO carts(account_id) VALUES (?) ON CONFLICT DO NOTHING").param(owner).update();
        long version = db.sql("""
                UPDATE carts SET version = version + 1, expires_at = statement_timestamp() + interval '7 days'
                WHERE account_id = ?
                  AND CASE WHEN expires_at > statement_timestamp() THEN version ELSE 0 END = ?
                RETURNING version
                """).params(owner, expectedVersion).query(Long.class).optional().orElseThrow(Carts::stale);

        db.sql("DELETE FROM cart_items WHERE account_id = ?").param(owner).update();
        for (var item : items.stream().sorted(Comparator.comparing(Item::sku)).toList()) {
            int inserted = db.sql("""
                    INSERT INTO cart_items(account_id, sku, quantity, accepted_price_paise)
                    SELECT ?, sku, ?, unit_price_paise FROM products WHERE sku = ? AND unit_price_paise = ? FOR SHARE
                    """).params(owner, item.quantity(), item.sku(), item.expectedUnitPricePaise()).update();
            if (inserted == 0) {
                throw stale();
            }
        }
        return contents(owner, version, false);
    }

    // Recheck against PostgreSQL inside order placement, never a client or cache snapshot.
    @Transactional(propagation = Propagation.MANDATORY)
    public Cart forCheckout(UUID owner, long expectedVersion) {
        long version = db.sql("""
                SELECT version FROM carts WHERE account_id = ? AND version = ?
                  AND expires_at > statement_timestamp() FOR UPDATE
                """).params(owner, expectedVersion).query(Long.class).optional().orElseThrow(Carts::stale);
        Cart cart = contents(owner, version, true);
        if (cart.items().isEmpty() || cart.items().stream().anyMatch(Line::priceChanged)) {
            throw stale();
        }
        return cart;
    }

    private Cart contents(UUID owner, long version, boolean lockPrices) {
        var items = db.sql("""
                SELECT i.sku, p.name, i.quantity, p.unit_price_paise,
                       i.accepted_price_paise <> p.unit_price_paise AS price_changed
                FROM cart_items i JOIN products p ON p.sku = i.sku
                WHERE i.account_id = ? ORDER BY i.sku COLLATE "C"
                """ + (lockPrices ? " FOR SHARE OF p" : "")).param(owner).query(Line.class).list();
        long total = items.stream().mapToLong(line -> line.unitPricePaise() * line.quantity()).sum();
        return new Cart(version, items, total);
    }

    private static ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Review your cart and current prices.");
    }
}
