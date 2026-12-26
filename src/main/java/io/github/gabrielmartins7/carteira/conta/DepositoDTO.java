package io.github.gabrielmartins7.carteira.conta;

import java.math.BigDecimal;

/** O corpo do {@code POST /usuarios/{id}/depositos}. Exemplo: {@code { "valor": 100.00 }}. */
public record DepositoDTO(@ValorEmReais BigDecimal valor) {
}
