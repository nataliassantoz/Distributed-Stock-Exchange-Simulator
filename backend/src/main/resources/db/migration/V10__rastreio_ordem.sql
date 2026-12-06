ALTER TABLE ordem ADD COLUMN rastreio VARCHAR(64);

UPDATE ordem SET rastreio = CONCAT('ORD-LEGADO-', CAST(id AS VARCHAR(20)));

CREATE INDEX ix_ordem_rastreio ON ordem (rastreio);
