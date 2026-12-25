ALTER TABLE products ADD COLUMN category VARCHAR(40) NOT NULL DEFAULT 'general'
    CHECK (category ~ '^[a-z][a-z0-9-]{0,39}$');
UPDATE products SET category = 'stationery' WHERE sku IN ('PEN-01', 'BOOK-01');
UPDATE products SET category = 'drinkware' WHERE sku = 'MUG-01';
CREATE INDEX products_category_price_idx ON products(category, unit_price_paise, sku);
CREATE INDEX products_price_idx ON products(unit_price_paise, sku);
