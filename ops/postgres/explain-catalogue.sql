-- Run in a disposable OrderFlow database after Flyway has applied the catalogue indexes.
BEGIN;
INSERT INTO products (sku, name, category, unit_price_paise)
SELECT 'BENCH-' || g, 'Synthetic catalogue item ' || g, 'benchmark', 1500
FROM generate_series(1, 50000) AS g;
INSERT INTO products (sku, name, category, unit_price_paise)
VALUES ('BENCH-TRACER', 'Synthetic tracer item', 'benchmark', 1500);
-- Model a settled catalogue after GIN maintenance has processed the fresh inserts.
SELECT gin_clean_pending_list('products_name_trigram_idx');
SELECT gin_clean_pending_list('products_sku_trigram_idx');
ANALYZE products;

-- Previous literal substring predicate.
EXPLAIN (ANALYZE, BUFFERS)
SELECT sku, name FROM products
WHERE position('tracer' in lower(name)) > 0 OR position('tracer' in lower(sku)) > 0
ORDER BY name, sku LIMIT 20;

-- Current literal substring predicate with an indexable pattern.
EXPLAIN (ANALYZE, BUFFERS)
SELECT sku, name FROM products
WHERE lower(name) LIKE '%tracer%' ESCAPE '!' OR lower(sku) LIKE '%tracer%' ESCAPE '!'
ORDER BY name, sku LIMIT 20;
ROLLBACK;
