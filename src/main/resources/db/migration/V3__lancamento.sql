-- O EXTRATO: uma linha para cada vez que um saldo muda. Exemplo, Ana deposita 100 e paga 30 a Beto:
--
--   id | conta | tipo                    | valor   | saldo_depois | transferencia_id
--    1 | Ana   | DEPOSITO                |  100.00 |       100.00 |
--    2 | Ana   | TRANSFERENCIA_ENVIADA   |  -30.00 |        70.00 | 1
--    3 | Beto  | TRANSFERENCIA_RECEBIDA  |   30.00 |        30.00 | 1
--
-- PARTIDAS DOBRADAS: a transferência 1 tem duas linhas, e elas somam ZERO (-30 + 30). Se um dia não
-- somarem, dinheiro sumiu ou apareceu, e dá para saber em qual transferência.
-- (O depósito tem uma linha só: o dinheiro vem de fora. Um banco teria também uma conta "mundo externo".)
CREATE TABLE lancamento (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    conta_id         BIGINT         NOT NULL CONSTRAINT fk_lancamento_conta REFERENCES conta (id),
    transferencia_id BIGINT                  CONSTRAINT fk_lancamento_transferencia REFERENCES transferencia (id),
    tipo             VARCHAR(30)    NOT NULL,
    -- Com sinal: positivo entrou, negativo saiu. Assim, o saldo é simplesmente a soma da coluna.
    valor            NUMERIC(19, 2) NOT NULL,
    -- O saldo logo depois desta linha. Mostra em qual linha a conta deixou de bater, se isso acontecer.
    saldo_depois     NUMERIC(19, 2) NOT NULL,
    criado_em        TIMESTAMPTZ    NOT NULL,

    CONSTRAINT ck_lancamento_saldo CHECK (saldo_depois >= 0),
    -- Cada tipo só aceita o sinal certo, e só os de transferência apontam para uma transferência.
    CONSTRAINT ck_lancamento_tipo CHECK (
        (tipo IN ('SALDO_INICIAL', 'DEPOSITO') AND valor > 0 AND transferencia_id IS NULL)     OR
        (tipo = 'TRANSFERENCIA_RECEBIDA'       AND valor > 0 AND transferencia_id IS NOT NULL) OR
        (tipo = 'TRANSFERENCIA_ENVIADA'        AND valor < 0 AND transferencia_id IS NOT NULL)
    ),
    -- A mesma transferência não pode sair duas vezes nem entrar duas vezes.
    CONSTRAINT uk_lancamento_transferencia_tipo UNIQUE (transferencia_id, tipo)
);

-- O extrato é sempre "desta conta, do mais novo para o mais velho". Com este índice, o banco vai direto à
-- página pedida, sem ler nem ordenar a conta inteira.
CREATE INDEX ix_lancamento_conta ON lancamento (conta_id, id DESC);

-- QUEM JÁ TINHA SALDO. Antes desta versão, o saldo mudava sem deixar linha. Não inventamos o passado:
-- registramos uma linha de abertura, e o extrato passa a valer daqui em diante.
INSERT INTO lancamento (conta_id, tipo, valor, saldo_depois, criado_em)
SELECT id, 'SALDO_INICIAL', saldo, saldo, now() FROM conta WHERE saldo > 0 ORDER BY id;

-- NADA É APAGADO. Um gatilho (trigger) é código que o banco roda sozinho quando algo acontece na tabela.
-- Este recusa qualquer UPDATE, DELETE ou TRUNCATE, venha do Java ou de um script rodado na mão.
-- Errou uma transferência? Faz-se outra ao contrário, e as duas ficam no histórico, como num banco.
CREATE FUNCTION recusar_alteracao() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    -- TG_TABLE_NAME e TG_OP dizem a tabela e o comando. Exemplo: "lancamento é só de inclusão: DELETE recusado".
    RAISE EXCEPTION '% é só de inclusão: % recusado', TG_TABLE_NAME, TG_OP;
END $$;

CREATE TRIGGER tg_lancamento_imutavel BEFORE UPDATE OR DELETE OR TRUNCATE ON lancamento
    FOR EACH STATEMENT EXECUTE FUNCTION recusar_alteracao();

CREATE TRIGGER tg_transferencia_imutavel BEFORE UPDATE OR DELETE OR TRUNCATE ON transferencia
    FOR EACH STATEMENT EXECUTE FUNCTION recusar_alteracao();
