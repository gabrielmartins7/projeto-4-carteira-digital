package io.github.gabrielmartins7.carteira.transferencia;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * O que os outros sistemas ficam sabendo de uma transferência. Vira este JSON:
 * <pre>
 * {"eventoId":"7c9e6679-...","transferenciaId":42,"recebedorId":3,"valor":30.00,"ocorridaEm":"2026-12-26T22:02:35Z"}
 * </pre>
 *
 * <p>Diferente do {@link TransferenciaFeitaEvent}, que só circula dentro da carteira, este é um <b>contrato</b>: o
 * serviço de notificações (projeto 5) lê estes nomes. Renomear um campo aqui quebra o programa de lá.
 *
 * <p>Sem nome, CPF, e-mail nem saldo: só o necessário para avisar.
 */
record TransferenciaFeitaMensagemDTO(UUID eventoId, Long transferenciaId, Long recebedorId, BigDecimal valor,
		Instant ocorridaEm) {

	/** O endereço do evento. O serviço de notificações pede exatamente este texto. */
	static final String TIPO = "transferencia.feita";

	static TransferenciaFeitaMensagemDTO de(TransferenciaDomain transferencia) {
		return new TransferenciaFeitaMensagemDTO(UUID.randomUUID(), transferencia.getId(),
				transferencia.getRecebedorId(), transferencia.getValor(), transferencia.getCriadaEm());
	}

}
