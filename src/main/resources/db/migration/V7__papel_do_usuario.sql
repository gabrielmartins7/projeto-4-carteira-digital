-- O PAPEL diz o que a pessoa pode fazer nos sistemas. Não confundir com o "tipo", que diz quem ela é (CPF ou CNPJ).
--   USUARIO   usa a própria conta. É o de todo mundo que se cadastra
--   ADMIN     também cuida das falhas do serviço de notificações. NÃO abre a conta dos outros
--
-- O cadastro não pergunta o papel: se perguntasse, qualquer um se cadastraria como ADMIN. Quem promove é quem tem acesso
-- ao banco:
--   UPDATE usuario SET papel = 'ADMIN' WHERE email = 'ana@exemplo.com';
--
-- DEFAULT: os usuários que já existem viram USUARIO, o papel com menos poder.
ALTER TABLE usuario ADD COLUMN papel VARCHAR(10) NOT NULL DEFAULT 'USUARIO'
    CONSTRAINT ck_usuario_papel CHECK (papel IN ('USUARIO', 'ADMIN'));
