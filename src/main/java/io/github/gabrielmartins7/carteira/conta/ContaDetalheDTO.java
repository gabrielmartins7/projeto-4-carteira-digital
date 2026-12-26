package io.github.gabrielmartins7.carteira.conta;

import java.math.BigDecimal;

/** O que a API devolve sobre uma conta. */
public record ContaDetalheDTO(Long usuarioId, BigDecimal saldo) {

	static ContaDetalheDTO de(ContaDomain conta) {
		return new ContaDetalheDTO(conta.getUsuarioId(), conta.getSaldo());
	}

}
