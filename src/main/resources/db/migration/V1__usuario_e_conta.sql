-- O Flyway roda cada arquivo desta pasta uma única vez, na ordem do número (V1, V2, V3...).
-- REGRA: depois do push, não edite uma migration. Para corrigir algo, crie a próxima.
--
-- POR QUE TANTAS REGRAS NO BANCO, SE O JAVA JÁ VALIDA?
-- O Java dá a mensagem bonita. O banco é a última barreira: vale também para um bug nosso, para um
-- script rodado na mão e para outro sistema que use a mesma tabela.

CREATE TABLE usuario (
    -- identity = o banco gera o número (o AUTO_INCREMENT do MySQL).
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome       VARCHAR(120) NOT NULL,
    tipo       VARCHAR(10)  NOT NULL,
    -- Sem pontos nem traços. Texto, e não número: CPF pode começar com zero, e o CNPJ novo tem letras.
    documento  VARCHAR(14)  NOT NULL,
    email      VARCHAR(254) NOT NULL,
    -- O hash, nunca a senha. Exemplo: {bcrypt}$2a$10$N9qo8uLOickgx2ZMRZoMye...
    senha_hash VARCHAR(255) NOT NULL,
    -- timestamptz = um ponto exato no tempo. O "timestamp" puro não diz de qual fuso é o horário.
    criado_em  TIMESTAMPTZ  NOT NULL,

    -- As restrições têm nome para o Java saber QUAL foi violada e apontar o campo certo.
    CONSTRAINT uk_usuario_documento UNIQUE (documento),
    CONSTRAINT uk_usuario_email     UNIQUE (email),
    -- Para o banco, 'Ana@x.com' e 'ana@x.com' são diferentes. Gravando só minúsculas, o UNIQUE funciona.
    CONSTRAINT ck_usuario_email     CHECK (email = lower(email)),
    -- Comum tem CPF (11 números); lojista tem CNPJ (12 números ou letras + 2 números).
    -- Também garante que o tipo é um dos dois: qualquer outro não casa com nenhuma das linhas.
    CONSTRAINT ck_usuario_documento CHECK (
        (tipo = 'COMUM'   AND documento ~ '^[0-9]{11}$') OR
        (tipo = 'LOJISTA' AND documento ~ '^[0-9A-Z]{12}[0-9]{2}$')
    )
);

-- O dinheiro fica numa tabela separada do usuário. Uma transferência trava a linha que altera: assim ela
-- trava só a conta, e o usuário pode trocar de e-mail ao mesmo tempo sem esperar.
CREATE TABLE conta (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- REFERENCES impede conta sem dono; UNIQUE impede duas contas para o mesmo dono.
    usuario_id BIGINT NOT NULL CONSTRAINT fk_conta_usuario REFERENCES usuario (id),
    -- NUMERIC(19,2) = até 17 dígitos antes da vírgula e 2 depois, com valor exato.
    -- Nunca DOUBLE para dinheiro: nele, 0.1 + 0.2 dá 0.30000000000000004.
    saldo      NUMERIC(19, 2) NOT NULL,

    CONSTRAINT uk_conta_usuario UNIQUE (usuario_id),
    -- A última barreira contra saldo negativo, haja o que houver no Java.
    CONSTRAINT ck_conta_saldo   CHECK (saldo >= 0)
);
