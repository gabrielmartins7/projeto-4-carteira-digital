package io.github.gabrielmartins7.carteira.transferencia;

import java.math.BigDecimal;
import java.time.Instant;

/** O que a API devolve depois de transferir. Não mostra saldo nenhum: quem recebe não deve ver o de quem paga. */
public record Comprovante(Long id, BigDecimal value, Long payer, Long payee, Instant criadaEm) {

	static Comprovante de(Transferencia transferencia) {
		return new Comprovante(transferencia.getId(), transferencia.getValor(), transferencia.getPagadorId(),
				transferencia.getRecebedorId(), transferencia.getCriadaEm());
	}

}
