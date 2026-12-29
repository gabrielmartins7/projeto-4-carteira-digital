-- UMA LINHA POR APARELHO em que a pessoa entrou. É o que permite continuar logado sem digitar a senha, e também sair.
--
-- O login passa a entregar DOIS tokens:
--   token de acesso      vai em todo pedido    vale 15 minutos    não fica guardado aqui, e não dá para cancelar
--   token de renovação   só pede outro par     vale 30 dias       tem uma linha aqui, e por isso dá para cancelar
--
-- Exemplo:
--   id      | usuario_id | token_hash | token_anterior_hash | renovada_em | encerrada_em
--   6f1c... |          1 | a91f...    | 03bc...             | 10:15       |                <- o celular da Ana
--   b07e... |          1 | 77d0...    |                     | 09:00       | 09:40          <- ela saiu no tablet
CREATE TABLE sessao (
    id                  UUID        PRIMARY KEY,
    usuario_id          BIGINT      NOT NULL CONSTRAINT fk_sessao_usuario REFERENCES usuario,
    -- Só o hash (SHA-256), nunca o token: quem copiar esta tabela não consegue entrar na conta de ninguém.
    token_hash          CHAR(64)    NOT NULL,
    -- O token que valia antes do atual. Serve para perceber que alguém guardou uma cópia: veja o SessaoService.
    token_anterior_hash CHAR(64),
    criada_em           TIMESTAMPTZ NOT NULL,
    renovada_em         TIMESTAMPTZ NOT NULL,
    expira_em           TIMESTAMPTZ NOT NULL,
    -- Nulo = continua aberta.
    encerrada_em        TIMESTAMPTZ
);

-- Para o "sair de todos os aparelhos", que procura pela pessoa.
CREATE INDEX ix_sessao_usuario ON sessao (usuario_id);
