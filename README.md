# Carteira digital

[![CI](https://github.com/gabrielmartins7/projeto-4-carteira-digital/actions/workflows/ci.yml/badge.svg)](https://github.com/gabrielmartins7/projeto-4-carteira-digital/actions/workflows/ci.yml)

API de transferências entre usuários e lojistas, sem perder nem duplicar dinheiro. Projeto de estudo, com dados fictícios, baseado no [desafio público do PicPay](https://github.com/PicPay/picpay-desafio-backend).

**Stack:** Java 25, Spring Boot 4, PostgreSQL 18, RabbitMQ, Kafka, Spring Security, OpenAPI, Flyway, Testcontainers e k6.

## O que a carteira precisa garantir

1. Transferir não muda a soma de todos os saldos.
2. Nenhum saldo fica negativo, nem com 200 transferências ao mesmo tempo.
3. Repetir a mesma requisição não transfere duas vezes.
4. Se o autorizador externo cair, o erro é claro e nada é alterado.
5. Só o dono vê e usa a própria conta.

As cinco já valem, com testes para cada uma.

## Como o dinheiro não se perde

Na primeira versão, dois pedidos liam o mesmo saldo e um gravava por cima do outro. Com 200 pedidos simultâneos, uma conta com R$ 100 pagou R$ 1.000. Comparei quatro correções, e todas acertaram:

| Forma | 200 pagamentos à mesma loja | 200 pagamentos sem contas em comum |
|---|---|---|
| `UPDATE` atômico (`saldo = saldo - ?`) | 300 ms | 54 ms |
| **`SELECT ... FOR UPDATE`** (a escolhida) | **368 ms** | **67 ms** |
| Coluna de versão, com nova tentativa | 615 ms, 667 repetições | 65 ms |
| `SERIALIZABLE`, com nova tentativa | 899 ms, 1.496 repetições | 151 ms, 63 repetições |

Mediana de 7 rodadas, pool de 10 conexões, tudo na mesma máquina. Vale a comparação, não o número absoluto.

Escolhi o `FOR UPDATE` porque a regra do saldo continua no Java, num lugar só, e não há repetição a tratar. O `UPDATE` atômico foi mais rápido, e seria a troca a fazer se uma conta muito disputada virasse gargalo.

As contas são sempre trancadas em ordem de id, para não haver deadlock. Quem espera mais de 5 segundos recebe `503`, sem nada alterado.

## A prova com carga

A 200 pagamentos por segundo, com cliques duplos, tentativas de roubo e o banco derrubando as conexões no meio, a soma do dinheiro fecha no centavo. Na rodada normal, 95% dos pagamentos respondem em até 70 ms. Sem a trava, o mesmo teste reprova: sumiram R$ 297,17 em 25 segundos. Números, limites e como repetir em [carga/RESULTADOS.md](carga/RESULTADOS.md).

## O autorizador externo

Antes de mover dinheiro, a API pergunta a um autorizador, como no desafio. O padrão é um nosso, que sobe com o `compose.yaml` e responde sempre igual. A variável `CARTEIRA_AUTORIZADOR_URL` escolhe a resposta:

| Endereço | Resposta | A transferência dá |
|---|---|---|
| `http://localhost:8099/sim` (o padrão) | autoriza | `201` |
| `http://localhost:8099/nao` | nega | `422` |
| `http://localhost:8099/erro` | quebra | `503` |
| `https://util.devi.tools/api/v2/authorize` | sorteia: é o [do desafio](https://github.com/PicPay/picpay-desafio-backend) | `201` ou `422` |

A pergunta é feita fora da transação, sem conta trancada nem conexão ocupada, e com limite de tempo (1 s para conectar e 2 s para responder). Se ele demora, cai ou responde algo estranho, a API devolve `503` e não transfere. Os testes usam um autorizador falso, local.

## O aviso a quem recebeu

A carteira não avisa ninguém: ela publica o evento `transferencia.feita`, e o [serviço de notificações](https://github.com/gabrielmartins7/projeto-5-notificacoes-filas) cuida do resto.

Gravar o dinheiro e avisar outro sistema são duas operações, e a API pode cair entre elas. Por isso, cada transferência grava um evento em `evento_de_saida` **na mesma transação** do dinheiro: ou ficam os dois, ou nenhum.

A cada segundo, o publicador lê os pendentes e envia ao **RabbitMQ** ou ao **Kafka**, de onde o serviço de notificações os recebe. Quem escolhe é `carteira.outbox.broker` (`rabbitmq`, o padrão, ou `kafka`), ou a variável `CARTEIRA_OUTBOX_BROKER`. Trocar não perde nada: o que ainda não saiu está no banco.

- **Só marca como enviado o que foi confirmado:** o RabbitMQ precisa responder que guardou a mensagem **e** que achou uma fila para ela; o Kafka, que todas as cópias em dia a têm (`acks=all`).
- **Broker fora não atrapalha:** a carteira continua pagando, e os eventos esperam no banco.
- **Mais de uma cópia da API:** `FOR UPDATE SKIP LOCKED` faz cada uma pegar eventos diferentes.
- **Pelo menos uma vez:** se a API cair entre a confirmação e o `COMMIT`, o evento é enviado de novo. Quem recebe deve ignorar o `eventoId` repetido.
- **Ordem, no Kafka:** a chave é o id de quem recebeu, e os eventos da mesma pessoa vão para a mesma partição, em ordem.
- **Limpeza:** enviados há mais de 7 dias são apagados, às 3h.

### O contrato do evento

O formato está em [`exemplos/eventos/transferencia-feita-v1.json`](exemplos/eventos/transferencia-feita-v1.json), e um teste confere se o código continua igual a ele.

- **Acrescentar** um campo não muda a versão: quem não o conhece o ignora.
- **Renomear, tirar ou mudar o tipo** de um campo exige `"versao": 2`.
- **Sem nome, CPF, e-mail nem saldo.** Só ids: quem precisar do resto pergunta à carteira.

### O rastreio

Cada pedido HTTP ganha um número, devolvido no header `X-Rastreio-Id` e escrito em cada linha do log. Ele vai com o evento, no `correlation_id` da mensagem (no Kafka, no header `rastreioId`), e o serviço de notificações o escreve nos logs dele. Uma busca pelo número mostra a história nos dois serviços.

Limites conhecidos: com mais de uma cópia, a ordem entre eventos não é garantida, nem quando um envio falha e é repetido depois; e um lote inteiro (100) de eventos sem fila seguraria os seguintes.

## O login

`POST /login` troca e-mail e senha por dois tokens:

| | Token de acesso | Token de renovação |
|---|---|---|
| O que é | JWT assinado com RS256, só com o id e o papel | um valor sorteado |
| Para que serve | vai no header `Authorization: Bearer ...` de todo pedido | só pede um par novo, em `POST /login/renovar` |
| Quanto vale | 15 minutos | 30 dias, e o prazo recomeça a cada uso |
| Dá para cancelar? | não: a API não o guarda | sim: o hash dele fica na tabela `sessao` |


- **Só o dono:** o id da URL, ou o `payer` da transferência, precisa ser o do token. Senão, `403`, exista ou não a outra conta.
- **Fechado por padrão:** só cadastro, login, a chave pública, a documentação e `/actuator/health` são públicos.
- **Login errado não dá pistas:** e-mail inexistente e senha errada têm a mesma resposta e levam o mesmo tempo.
- **Limite de tentativas:** em 15 minutos, 5 por e-mail e endereço de internet, e 100 por endereço. Depois, `429` com `Retry-After`, exista ou não o e-mail. O endereço entra na conta para que ninguém tranque outra pessoa para fora errando a senha dela.
- **Limite de cadastros:** 10 por endereço em 15 minutos, contando os recusados. Sem isso, um programa encheria o banco, ou testaria uma lista de e-mails para saber quem é cliente.
- **Token de renovação só serve uma vez:** cada uso entrega outro. Se um já usado aparecer de novo, alguém tem uma cópia, e a sessão inteira é encerrada. O anterior ainda vale por 30 segundos, porque no celular a resposta pode se perder no caminho.
- **Sair:** `POST /login/sair` encerra este aparelho, e `POST /login/sair-de-todos`, todos.
- **Duas chaves:** a privada cria os tokens e nunca sai daqui. A pública fica em `GET /.well-known/jwks.json`, e com ela o serviço de notificações confere um token sem conseguir criar outro.
- **Chave privada:** vem da variável `CARTEIRA_TOKEN_CHAVE_PRIVADA` (RSA de 2048 bits, em Base64; gere com `openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 | openssl pkcs8 -topk8 -nocrypt -outform DER | base64 -w0`). Sem ela, a API sorteia uma ao subir, e os tokens antigos param de valer a cada reinício.
- **Papel:** todo cadastro nasce `USUARIO`. O `ADMIN` deposita e cuida das falhas do serviço de notificações, mas não abre a conta de ninguém. A API não promove: é um `UPDATE usuario SET papel = 'ADMIN' WHERE email = '...'` no banco, e vale a partir do próximo login ou renovação.

Limites conhecidos: depois de sair, ou de perder o papel de `ADMIN`, o token de acesso já entregue ainda vale por até 15 minutos; quem ataca de muitos endereços ao mesmo tempo tem 5 tentativas em cada um; e, atrás de um proxy, é preciso ligar o `server.forward-headers-strategy`, senão todos dividem o mesmo limite.

## O extrato

Cada mudança de saldo grava uma linha em `lancamento`. Uma transferência grava duas, `-30.00` e `+30.00`, que somam zero (partidas dobradas). O banco recusa `UPDATE` e `DELETE` nessas linhas: um erro se corrige com outra transferência, e as duas ficam no histórico.

O [exemplos/conferencia.sql](exemplos/conferencia.sql) lista as contas em que o saldo não bate com o extrato. O certo é voltar vazio, e os testes simultâneos exigem isso.

```bash
docker compose cp exemplos/conferencia.sql postgres:/tmp/ && docker compose exec postgres psql -U carteira -f /tmp/conferencia.sql
```

## Como rodar

Precisa do **JDK 25** no `JAVA_HOME` e do **Docker** ligado.

```bash
./mvnw spring-boot:run      # no Windows: .\mvnw.cmd spring-boot:run
```

A API fica em http://localhost:8080 e sobe sozinha o PostgreSQL, na porta 5433, e o autorizador, na 8099. Confira em http://localhost:8080/actuator/health.

Ou tudo em containers, só com o Docker:

```bash
docker compose --profile completo up --build
```

A cada PR, a esteira roda os testes, a prova do dinheiro com k6, confere a imagem Docker e procura nela falhas de segurança conhecidas. Depois do merge, publica a imagem em `ghcr.io/gabrielmartins7/carteira-api`, com o commit como etiqueta.

## API

Com a API no ar, a documentação completa fica em http://localhost:8080/swagger-ui.html, onde dá para testar cada chamada. O contrato está em [`exemplos/openapi.json`](exemplos/openapi.json), e um teste falha se a API mudar sem ele.

| Chamada | Resposta |
|---|---|
| `POST /login` | `200` com os tokens; `400`; `401` se o e-mail ou a senha estão errados; `429` se foram tentativas demais |
| `POST /login/renovar` | `200` com um par novo; `400`; `401` se a sessão terminou. Não mande o `Authorization` |
| `POST /login/sair` | `204`, mesmo que já tenha saído; `400` |
| `POST /login/sair-de-todos` | `204` |
| `GET /.well-known/jwks.json` | `200` com a chave pública dos tokens |
| `POST /usuarios` | `201` com o header `Location`; `400` com a mensagem por campo; `409` se o documento ou o e-mail já existe; `429` se foram cadastros demais |
| `GET /usuarios/{id}` | `200` com o CPF parcialmente escondido |
| `GET /usuarios/{id}/conta` | `200` com o saldo |
| `GET /usuarios/{id}/extrato?tamanho=20&antesDe=57` | `200` com as linhas mais novas primeiro e o `proximo`, para usar em `antesDe`; `400` |
| `POST /usuarios/{id}/depositos` | só para o `ADMIN`: `200` com o saldo novo; `400`; `403`; `404`; `503` |
| `POST /transfer` | `201` com o comprovante; `400` se o pedido está mal escrito ou sem `Idempotency-Key`; `422` se uma regra ou o autorizador não deixa; `503` se a conta ficou ocupada ou o autorizador não respondeu |

Fora cadastrar, entrar, renovar, sair e a chave pública, todas exigem o token de acesso: sem ele, `401`; com o de outra pessoa, `403`.

O `POST /transfer` segue o contrato do desafio: `{ "value": 30.00, "payer": 1, "payee": 2 }`, com os ids dos usuários. O `422` cobre saldo insuficiente, lojista pagando, transferência para si mesmo, usuário que não existe e chave reaproveitada em outro pagamento.

O header `Idempotency-Key` é obrigatório: um UUID novo por pagamento, repetido em cada nova tentativa. A repetição devolve o comprovante original, com `Idempotent-Replayed: true`, e não move dinheiro. Um pedido recusado não gasta a chave. O depósito, que aqui só simula a entrada de dinheiro, ainda não tem essa proteção.

```bash
curl -X POST localhost:8080/login -H "Content-Type: application/json" --data "@exemplos/login.json"

curl -i -X POST localhost:8080/transfer -H "Content-Type: application/json" \
  -H "Authorization: Bearer COLE_O_TOKEN_AQUI" \
  -H "Idempotency-Key: 7c9e6679-7425-40de-944b-e07fc1f90ae7" --data "@exemplos/transferencia.json"
```

O tipo `COMUM` usa CPF, e o `LOJISTA` usa CNPJ, no formato antigo ou no novo, com letras. A máscara é opcional. Cadastrar abre a conta com saldo zero.

```bash
curl -i -X POST localhost:8080/usuarios -H "Content-Type: application/json" --data "@exemplos/usuario-comum.json"
```

No PowerShell, use `curl.exe`. O depósito é uma simulação, sem dinheiro de verdade por trás, e por isso só o administrador o faz. O log diz qual administrador depositou; o extrato, ainda não.

## Organização do código

Uma pasta por assunto (`conta`, `transferencia`, `usuario`, `login`, `outbox`...), e o nome da classe diz o papel dela: `Controller`, `Service`, `Repository`, `Domain` (tabela), `DTO` (entrada e saída da API), `Enum`, `Client` (chama outro sistema), `Handler` e `Config`.

## Testes

```bash
./mvnw verify               # sobe um PostgreSQL descartável com Testcontainers
```

Incluem 200 transferências simultâneas, pagamentos cruzados e um deadlock provocado. A medição da tabela acima roda à parte:

```bash
./mvnw test "-Dtest=QuatroFormasTest#medir" "-Dmedir=true"
```
