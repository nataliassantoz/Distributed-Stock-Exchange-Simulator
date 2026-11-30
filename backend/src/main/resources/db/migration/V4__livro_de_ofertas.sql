ALTER TABLE ativo ADD COLUMN ultima_sequencia_ordem BIGINT NOT NULL DEFAULT 0;
ALTER TABLE ordem ADD COLUMN sequencia_chegada BIGINT;

UPDATE ordem
SET sequencia_chegada = ordenada.sequencia
FROM (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY ativo_id ORDER BY criada_em, id) AS sequencia
    FROM ordem
) ordenada
WHERE ordem.id = ordenada.id;

UPDATE ativo
SET ultima_sequencia_ordem = COALESCE((
    SELECT MAX(o.sequencia_chegada) FROM ordem o WHERE o.ativo_id = ativo.id
), 0);

ALTER TABLE ordem ALTER COLUMN sequencia_chegada SET NOT NULL;
ALTER TABLE ordem ADD CONSTRAINT uk_ordem_ativo_sequencia UNIQUE (ativo_id, sequencia_chegada);

DROP INDEX ix_ordem_processamento;
CREATE INDEX ix_ordem_processamento ON ordem (ativo_id, status, reserva_ativa);
