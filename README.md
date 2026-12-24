# Carteira digital

API de transferências entre usuários e lojistas, sem perder nem duplicar dinheiro. Projeto de estudo, em construção, com dados fictícios, baseado no [desafio público do PicPay](https://github.com/PicPay/picpay-desafio-backend).

**Stack:** Java 25, Spring Boot 4, PostgreSQL 18, Flyway e Testcontainers.

## O que a carteira precisa garantir

1. Transferir não muda a soma de todos os saldos.
2. Nenhum saldo fica negativo, nem com 200 transferências ao mesmo tempo.
3. Repetir a mesma requisição não transfere duas vezes.
4. Se o autorizador externo cair, o erro é claro e nada é alterado.

> **Defeito conhecido:** a transferência atual é a versão ingênua e ainda não cumpre as garantias 1 e 2 com pedidos simultâneos. Em 3 medições, uma conta com R$ 100 pagou R$ 1.000, e uma loja que deveria ter R$ 200 ficou com cerca de R$ 30. A correção é o próximo passo.

## Como rodar

Precisa do **JDK 25** no `JAVA_HOME` e do **Docker** ligado.

```bash
./mvnw spring-boot:run      # no Windows: .\mvnw.cmd spring-boot:run
```

A API fica em http://localhost:8080 e sobe sozinha o PostgreSQL, na porta 5433. Confira em http://localhost:8080/actuator/health.

## API

| Chamada | Resposta |
|---|---|
| `POST /usuarios` | `201` com o header `Location`; `400` com a mensagem por campo; `409` se o documento ou o e-mail já existe |
| `GET /usuarios/{id}` | `200` com o CPF parcialmente escondido; `404` |
| `GET /usuarios/{id}/conta` | `200` com o saldo; `404` |
| `POST /usuarios/{id}/depositos` | `200` com o saldo novo; `400`; `404` |
| `POST /transfer` | `201` com o comprovante; `400` se o pedido está mal escrito; `422` se uma regra não deixa |

O `POST /transfer` segue o contrato do desafio: `{ "value": 30.00, "payer": 1, "payee": 2 }`, com os ids dos usuários. O `422` cobre saldo insuficiente, lojista pagando, transferência para si mesmo e usuário que não existe.

O tipo `COMUM` usa CPF, e o `LOJISTA` usa CNPJ, no formato antigo ou no novo, com letras. A máscara é opcional. Cadastrar abre a conta com saldo zero.

```bash
curl -i -X POST localhost:8080/usuarios -H "Content-Type: application/json" --data "@exemplos/usuario-comum.json"
```

No PowerShell, use `curl.exe`. Ainda não há login: não publique esta API.

## Testes

```bash
./mvnw verify               # sobe um PostgreSQL descartável com Testcontainers
```

Os testes com 200 transferências simultâneas estão desligados, porque falham com a versão ingênua. Para vê-los falhar:

```bash
./mvnw test "-Dtest=TransferenciasSimultaneasTest" "-Dsimultaneas=true"
```
