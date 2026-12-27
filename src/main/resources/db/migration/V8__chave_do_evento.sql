-- De quem é o evento. O Kafka divide um tópico em partições e só garante a ordem DENTRO de cada uma. Ele escolhe a partição
-- pela chave: a mesma chave cai sempre na mesma. Usamos o id de quem recebeu:
--   recebedor 3    sempre na partição 0    os eventos dele ficam na ordem em que saíram
--   recebedor 8    sempre na partição 2    andam ao mesmo tempo que os do 3, sem um esperar o outro
--
-- Com o RabbitMQ, ela não é usada.
--
-- Aceita nulo: os eventos de antes desta versão não têm. Sem chave, o Kafka escolhe qualquer partição.
ALTER TABLE evento_de_saida ADD COLUMN chave TEXT;
