-- O id do pedido HTTP que gerou o evento. Ele viaja com a mensagem e aparece nos logs dos dois serviços.
--
-- Por que gravar aqui? Quem envia ao RabbitMQ é o publicador, 1 segundo depois e em outra thread: nessa hora, o pedido
-- HTTP já terminou, e ninguém mais saberia o id dele.
--
-- Por que fora do "conteudo"? O conteúdo é a carta: o que aconteceu com o dinheiro. O rastreio é o código no envelope.
--
-- Aceita nulo: os eventos gravados antes desta versão não têm. Assim, a coluna nova não quebra nada do que já existe.
ALTER TABLE evento_de_saida ADD COLUMN rastreio_id UUID;
