package io.github.mohith027.orderflow.inventory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Profile("postgres")
@RequestMapping("/api/v1/admin/inventory/{sku}")
class InventoryController {
    private final JdbcClient db;

    InventoryController(JdbcClient db) {
        this.db = db;
    }

    record Stock(String sku, int onHand, int reserved, int available, long version) {}
    record Adjustment(@NotNull @Min(0) @Max(1_000_000_000) Integer onHand, @NotNull @Min(0) Long version) {}

    @GetMapping
    Stock read(@PathVariable String sku) {
        return db.sql("""
                SELECT p.sku, coalesce(i.on_hand, 0) AS on_hand, coalesce(i.reserved, 0) AS reserved,
                       coalesce(i.on_hand - i.reserved, 0) AS available, coalesce(i.version, 0) AS version
                FROM products p LEFT JOIN inventory i ON i.sku = p.sku WHERE p.sku = ?
                """).param(sku).query(Stock.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown product."));
    }

    @PutMapping
    @Transactional
    public Stock adjust(@PathVariable String sku, @Valid @RequestBody Adjustment input) {
        // New imports start at zero stock. Initialize once even when two admins race.
        db.sql("""
                INSERT INTO inventory(sku, on_hand) SELECT sku, 0 FROM products WHERE sku = ?
                ON CONFLICT (sku) DO NOTHING
                """).param(sku).update();
        int changed = db.sql("""
                UPDATE inventory SET on_hand = ?, version = version + 1
                WHERE sku = ? AND version = ? AND reserved <= ?
                """).params(input.onHand(), sku, input.version(), input.onHand()).update();
        Stock stock = read(sku);
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Reload stock and check held units.");
        }
        return stock;
    }
}
