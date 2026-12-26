package io.github.gabrielmartins7.carteira.conta;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Uma linha do extrato, como a API mostra.
 * <pre>
 * { "id": 2, "tipo": "TRANSFERENCIA_ENVIADA", "valor": -30.00, "saldoDepois": 70.00,
 *   "pessoa": "Beto", "criadoEm": "2026-12-25T12:00:00Z" }
 * </pre>
 *
 * @param pessoa quem pagou ou recebeu do outro lado; nulo no depósito. Só o nome: nem CPF, nem e-mail
 */
public record ItemDoExtratoDTO(Long id, TipoLancamentoEnum tipo, BigDecimal valor, BigDecimal saldoDepois, String pessoa,
		Instant criadoEm) {
}
