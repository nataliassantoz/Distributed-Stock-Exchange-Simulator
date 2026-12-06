ALTER TABLE posicao ADD COLUMN preco_medio NUMERIC(19,4);

UPDATE posicao p
SET preco_medio = COALESCE((
        SELECT SUM(n.preco_execucao * n.quantidade) / SUM(n.quantidade)
        FROM negociacao n
        JOIN ordem o ON o.id = n.ordem_compra_id
        WHERE o.usuario_id = p.usuario_id AND o.ativo_id = p.ativo_id
    ), a.preco_inicial)
FROM ativo a
WHERE a.id = p.ativo_id AND p.quantidade > 0;

ALTER TABLE posicao ADD CONSTRAINT ck_posicao_preco_medio CHECK (preco_medio IS NULL OR preco_medio > 0);
