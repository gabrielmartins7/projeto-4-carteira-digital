-- CONFERÊNCIA: mostra as contas em que o saldo não bate com o extrato. O certo é voltar 0 linhas.
--
-- O saldo está guardado em dois lugares: pronto, em conta.saldo (rápido de ler), e aos pedaços, na soma dos
-- lançamentos (a história). Um confere o outro. Bancos rodam algo assim todo dia: chama-se conciliação.
WITH linha AS (
    -- sum(...) OVER (... ORDER BY id) = soma acumulada, linha a linha, dentro de cada conta.
    SELECT conta_id, valor, saldo_depois,
           sum(valor) OVER (PARTITION BY conta_id ORDER BY id) AS soma_ate_aqui
    FROM lancamento
)
SELECT c.usuario_id,
       c.saldo,
       coalesce(sum(l.valor), 0)                                  AS soma_do_extrato,
       count(*) FILTER (WHERE l.saldo_depois <> l.soma_ate_aqui)  AS linhas_erradas
FROM conta c
LEFT JOIN linha l ON l.conta_id = c.id
GROUP BY c.id
HAVING c.saldo <> coalesce(sum(l.valor), 0)
    OR count(*) FILTER (WHERE l.saldo_depois <> l.soma_ate_aqui) > 0
ORDER BY c.usuario_id;
