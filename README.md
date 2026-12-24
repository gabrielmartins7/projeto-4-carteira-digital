# Carteira digital

API de transferências entre usuários e lojistas, sem perder nem duplicar dinheiro. Projeto de estudo, em construção, com dados fictícios, baseado no [desafio público do PicPay](https://github.com/PicPay/picpay-desafio-backend).

**Stack:** Java 25, Spring Boot 4, PostgreSQL 18, Flyway e Testcontainers.

## O que a carteira precisa garantir

1. Transferir não muda a soma de todos os saldos.
2. Nenhum saldo fica negativo, nem com 200 transferências ao mesmo tempo.
3. Repetir a mesma requisição não transfere duas vezes.
4. Se o autorizador externo cair, o erro é claro e nada é alterado.

## Como rodar

Precisa do **JDK 25** no `JAVA_HOME` e do **Docker** ligado.

```bash
./mvnw spring-boot:run      # no Windows: .\mvnw.cmd spring-boot:run
```

A API fica em http://localhost:8080 e sobe sozinha o PostgreSQL, na porta 5433. Confira em http://localhost:8080/actuator/health.

## Testes

```bash
./mvnw verify               # sobe um PostgreSQL descartável com Testcontainers
```
