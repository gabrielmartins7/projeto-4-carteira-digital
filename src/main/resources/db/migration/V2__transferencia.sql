-- Uma linha por transferência aceita. Serve de prova: comparando esta tabela com os saldos, dá para
-- descobrir se algum dinheiro sumiu ou apareceu.
CREATE TABLE transferencia (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    pagador_id   BIGINT         NOT NULL CONSTRAINT fk_transferencia_pagador   REFERENCES usuario (id),
    recebedor_id BIGINT         NOT NULL CONSTRAINT fk_transferencia_recebedor REFERENCES usuario (id),
    valor        NUMERIC(19, 2) NOT NULL,
    criada_em    TIMESTAMPTZ    NOT NULL,

    CONSTRAINT ck_transferencia_valor   CHECK (valor > 0),
    -- <> é o "diferente" do SQL: ninguém transfere para si mesmo.
    CONSTRAINT ck_transferencia_pessoas CHECK (pagador_id <> recebedor_id)
);
