-- O OUTBOX ("caixa de saída"): os eventos que a carteira precisa contar para outros sistemas.
--
-- O problema: gravar no banco e avisar outro sistema são DUAS coisas, e a API pode cair entre elas.
--   COMMIT do dinheiro -> (cai aqui) -> envia o aviso     o dinheiro mudou, e ninguém fica sabendo
--   envia o aviso -> (cai aqui) -> COMMIT do dinheiro     alguém é avisado de um dinheiro que não chegou
-- Inverter a ordem só troca o defeito.
--
-- A solução: gravar o evento AQUI, na mesma transação do dinheiro. Ou os dois ficam, ou nenhum. Depois, com
-- calma, outra parte do programa lê esta tabela e envia. Exemplo:
--
--   id | tipo                 | conteudo                                    | criado_em | publicado_em
--    1 | transferencia.feita  | {"transferenciaId": 41, "valor": 30.00,...} | 10:00:00  | 10:00:01
--    2 | transferencia.feita  | {"transferenciaId": 42, "valor": 15.00,...} | 10:00:05  |              <- falta enviar
CREATE TABLE evento_de_saida (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- Identifica o evento fora daqui. Quem recebe usa para perceber que já viu este, se ele chegar duas vezes.
    evento_id    UUID         NOT NULL CONSTRAINT uk_evento_de_saida_evento UNIQUE,
    -- O "endereço" no RabbitMQ (routing key). Exemplo: transferencia.feita
    tipo         VARCHAR(100) NOT NULL,
    -- JSONB: o PostgreSQL confere se é um JSON válido e deixa consultar por dentro.
    -- Exemplo: SELECT conteudo->>'valor' FROM evento_de_saida;
    conteudo     JSONB        NOT NULL,
    criado_em    TIMESTAMPTZ  NOT NULL,
    -- Nulo = ainda não foi enviado.
    publicado_em TIMESTAMPTZ
);

-- ÍNDICE PARCIAL: só entram as linhas do WHERE. Com 1 milhão de eventos enviados e 3 pendentes, ele tem 3
-- linhas, e a pergunta "o que falta enviar?" continua instantânea.
CREATE INDEX ix_evento_de_saida_pendente ON evento_de_saida (id) WHERE publicado_em IS NULL;
