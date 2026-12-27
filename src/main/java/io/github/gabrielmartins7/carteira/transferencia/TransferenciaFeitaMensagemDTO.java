package io.github.gabrielmartins7.carteira.transferencia;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * O que os outros sistemas ficam sabendo de uma transferência. Vira este JSON:
 * <pre>
 * {"versao":1,"eventoId":"7c9e6679-...","transferenciaId":42,"recebedorId":3,"valor":30.00,"ocorridaEm":"2026-12-26T22:02:35Z"}
 * </pre>
 *
 * <p>É um <b>contrato</b>: o serviço de notificações (projeto 5) lê estes nomes. O exemplo oficial está em
 * {@code exemplos/eventos/transferencia-feita-v1.json}, e um teste confere se o código continua igual a ele.
 *
 * <p><b>O que pode mudar?</b>
 * <pre>
 * acrescentar um campo                    pode, e a versão continua 1: quem não o conhece o ignora
 * renomear, tirar ou mudar o tipo de um   NÃO pode na versão 1: quem lê quebraria. Crie a versão 2
 * </pre>
 * Exemplo de versão 2: {@code valor} passa de 30.00 para 3000, em centavos. O nome é o mesmo, e nada daria erro: o
 * serviço de lá só acharia que são três mil reais. O número da versão é o que permite perceber.
 *
 * <p>Sem nome, CPF, e-mail nem saldo: só o necessário para avisar. A mensagem fica em disco no RabbitMQ, aparece no
 * painel, e qualquer sistema novo pode pedir uma cópia. Quem precisar do nome pergunta à carteira pelo id.
 *
 * @param versao a versão deste formato, e não a do programa
 */
record TransferenciaFeitaMensagemDTO(int versao, UUID eventoId, Long transferenciaId, Long recebedorId, BigDecimal valor,
		Instant ocorridaEm) {

	/** O endereço do evento. O serviço de notificações pede exatamente este texto. */
	static final String TIPO = "transferencia.feita";

	private static final int VERSAO = 1;

	static TransferenciaFeitaMensagemDTO de(TransferenciaDomain transferencia) {
		return new TransferenciaFeitaMensagemDTO(VERSAO, UUID.randomUUID(), transferencia.getId(),
				transferencia.getRecebedorId(), transferencia.getValor(), transferencia.getCriadaEm());
	}

}
