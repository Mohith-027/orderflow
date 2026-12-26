CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX products_name_trigram_idx ON products USING GIN (lower(name) gin_trgm_ops);
CREATE INDEX products_sku_trigram_idx ON products USING GIN (lower(sku) gin_trgm_ops);
