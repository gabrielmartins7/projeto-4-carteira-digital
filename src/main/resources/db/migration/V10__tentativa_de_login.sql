-- Quantas vezes tentaram entrar, para barrar quem testa senhas sem parar.
--
-- Fica no banco, e não na memória da API: com duas cópias no ar, cada uma contaria só a metade, e reiniciar zeraria tudo.
--
--   chave (o hash de)            | tentativas | vence_em
--   ana@exemplo.com|203.0.113.7  |          5 | 10:15      <- a próxima é recusada até as 10:15
--   203.0.113.7                  |         12 | 10:22
CREATE TABLE tentativa_de_login (
    -- Hash, porque e-mail e endereço de internet são dados pessoais, e aqui só precisamos saber se são iguais.
    chave      CHAR(64)    PRIMARY KEY,
    tentativas INTEGER     NOT NULL,
    vence_em   TIMESTAMPTZ NOT NULL
);
