INSERT INTO ativo (ticker, nome, preco_inicial, preco_atual, quantidade_total)
VALUES ('TEC3', 'TechNova S.A.', 50.00, 50.00, 1000),
       ('ENE3', 'EnergiaSul S.A.', 80.00, 80.00, 1000),
       ('FIN3', 'FinanCorp S.A.', 30.00, 30.00, 1000)
ON CONFLICT (ticker) DO NOTHING;

\if :{?email}
UPDATE usuario
SET saldo_caixa = GREATEST(saldo_caixa, :saldo)
WHERE email = lower(:'email') AND tipo = 'HUMANO';

INSERT INTO posicao (usuario_id, ativo_id, quantidade, preco_medio)
SELECT u.id, a.id, :acoes, a.preco_atual
FROM usuario u
CROSS JOIN ativo a
WHERE u.email = lower(:'email') AND u.tipo = 'HUMANO'
  AND a.quantidade_total - COALESCE((SELECT SUM(p.quantidade) FROM posicao p WHERE p.ativo_id = a.id), 0) >= :acoes
ON CONFLICT (usuario_id, ativo_id) DO NOTHING;

SELECT u.email, u.saldo_caixa, a.ticker, p.quantidade
FROM usuario u
JOIN posicao p ON p.usuario_id = u.id
JOIN ativo a ON a.id = p.ativo_id
WHERE u.email = lower(:'email')
ORDER BY a.ticker;
\endif

SELECT ticker, nome, preco_atual, quantidade_total FROM ativo ORDER BY ticker;
