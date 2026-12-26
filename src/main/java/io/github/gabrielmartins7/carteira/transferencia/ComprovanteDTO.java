package io.github.gabrielmartins7.carteira.transferencia;

import java.math.BigDecimal;
import java.time.Instant;

/** O que a API devolve depois de transferir. Não mostra saldo nenhum: quem recebe não deve ver o de quem paga. */
public record ComprovanteDTO(Long id, BigDecimal value, Long payer, Long payee, Instant criadaEm) {

	static ComprovanteDTO de(TransferenciaDomain transferencia) {
		return new ComprovanteDTO(transferencia.getId(), transferencia.getValor(), transferencia.getPagadorId(),
				transferencia.getRecebedorId(), transferencia.getCriadaEm());
	}

}
