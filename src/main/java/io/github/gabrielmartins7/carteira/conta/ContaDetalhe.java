package io.github.gabrielmartins7.carteira.conta;

import java.math.BigDecimal;

/** O que a API devolve sobre uma conta. */
public record ContaDetalhe(Long usuarioId, BigDecimal saldo) {

	static ContaDetalhe de(Conta conta) {
		return new ContaDetalhe(conta.getUsuarioId(), conta.getSaldo());
	}

}
