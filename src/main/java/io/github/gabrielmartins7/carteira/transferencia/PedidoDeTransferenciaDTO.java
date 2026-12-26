package io.github.gabrielmartins7.carteira.transferencia;

import java.math.BigDecimal;

import io.github.gabrielmartins7.carteira.conta.ValorEmReais;
import jakarta.validation.constraints.NotNull;

/**
 * O corpo do {@code POST /transfer}. Exemplo: a usuária 1 paga R$ 10 ao usuário 2.
 * <pre>{ "value": 10.00, "payer": 1, "payee": 2 }</pre>
 *
 * <p>Os nomes estão em inglês porque o desafio do PicPay define este contrato. Num trabalho real também é
 * assim: o formato combinado com quem chama vale mais que o nosso padrão interno.
 *
 * @param payer id do usuário que paga
 * @param payee id do usuário que recebe
 */
public record PedidoDeTransferenciaDTO(

		@ValorEmReais BigDecimal value,

		@NotNull(message = "informe quem paga") Long payer,

		@NotNull(message = "informe quem recebe") Long payee) {
}
