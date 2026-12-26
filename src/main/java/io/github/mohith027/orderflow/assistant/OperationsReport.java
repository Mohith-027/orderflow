package io.github.mohith027.orderflow.assistant;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("postgres")
class OperationsReport {
    private final JdbcClient db;

    OperationsReport(JdbcClient db) {
        this.db = db;
    }

    record Sales(long ordersPlaced, long capturedPayments, long refundedPayments,
                 BigDecimal grossPaise, BigDecimal refundedPaise) {}

    record StockTotals(long trackedSkus, long outOfStockSkus, long lowStockSkus) {}

    record StockItem(String sku, int available) {}

    record Snapshot(OffsetDateTime from, OffsetDateTime asOf, Sales sales,
                    StockTotals stock, List<StockItem> lowStockItems) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot read(int days) {
        var asOf = db.sql("select transaction_timestamp()").query(OffsetDateTime.class).single();
        var from = asOf.minusDays(days);
        var sales = db.sql("""
                SELECT count(*) AS orders_placed,
                       count(*) FILTER (WHERE p.state IN ('CAPTURED', 'REFUNDED')) AS captured_payments,
                       count(*) FILTER (WHERE p.state = 'REFUNDED') AS refunded_payments,
                       coalesce(sum(p.amount_paise) FILTER (WHERE p.state IN ('CAPTURED', 'REFUNDED')), 0) AS gross_paise,
                       coalesce(sum(p.amount_paise) FILTER (WHERE p.state = 'REFUNDED'), 0) AS refunded_paise
                FROM orders o LEFT JOIN simulated_payments p ON p.order_id = o.id
                WHERE o.created_at >= ? AND o.created_at < ?
                """).params(from, asOf).query(Sales.class).single();
        var stock = db.sql("""
                SELECT count(*) AS tracked_skus,
                       count(*) FILTER (WHERE on_hand=reserved) AS out_of_stock_skus,
                       count(*) FILTER (WHERE on_hand-reserved BETWEEN 1 AND 5) AS low_stock_skus
                FROM inventory
                """).query(StockTotals.class).single();
        var low = db.sql("""
                SELECT sku, on_hand-reserved AS available FROM inventory
                WHERE on_hand-reserved <= 5 ORDER BY available, sku LIMIT 5
                """).query(StockItem.class).list();
        return new Snapshot(from, asOf, sales, stock, low);
    }
}
