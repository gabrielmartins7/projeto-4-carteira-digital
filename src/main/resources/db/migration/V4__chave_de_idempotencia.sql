-- IDEMPOTÊNCIA: fazer de novo tem o mesmo efeito de fazer uma vez.
--
-- O problema: a Ana paga R$ 30, a transferência acontece, e a internet cai antes de a resposta chegar. O
-- aplicativo não sabe se deu certo e tenta de novo. Sem proteção, ela paga R$ 60.
--
-- A solução: o aplicativo cria uma chave para CADA PAGAMENTO e manda a mesma em todas as tentativas dele.
-- Exemplo: 7c9e6679-7425-40de-944b-e07fc1f90ae7. Se a chave já está aqui, o pagamento já foi feito.
--
-- UUID é um tipo próprio do PostgreSQL: ocupa 16 bytes, contra 37 do mesmo valor em texto.
ALTER TABLE transferencia ADD COLUMN chave_idempotencia UUID;

-- A última barreira: a mesma pessoa não grava duas transferências com a mesma chave, haja o que houver no Java.
-- O pagador faz parte da regra para a chave de uma pessoa nunca atrapalhar a de outra.
ALTER TABLE transferencia
    ADD CONSTRAINT uk_transferencia_chave UNIQUE (pagador_id, chave_idempotencia);

-- As transferências antigas não têm chave, e não dá para preencher: o gatilho da V3 recusa UPDATE.
-- NOT VALID = "exija das linhas novas e não confira as antigas". Com um NOT NULL comum, esta migração falharia
-- em qualquer banco que já tivesse transferências, como o seu.
ALTER TABLE transferencia
    ADD CONSTRAINT ck_transferencia_chave CHECK (chave_idempotencia IS NOT NULL) NOT VALID;
