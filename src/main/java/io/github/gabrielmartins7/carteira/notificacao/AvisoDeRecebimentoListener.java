package io.github.gabrielmartins7.carteira.notificacao;

import io.github.gabrielmartins7.carteira.transferencia.TransferenciaFeitaEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Escuta as transferências feitas e avisa quem recebeu.
 *
 * <p>Se o aviso falhar, a transferência NÃO é desfeita: o dinheiro já mudou de mãos, e o extrato mostra. O
 * autorizador é diferente: sem o "sim" dele, nada acontece. Pergunte sempre: "sem isto, a operação vale?".
 *
 * <p><b>Limite conhecido:</b> a fila de avisos está na memória. Se a API for desligada à força, os que estavam
 * nela se perdem. Por isso cada transferência também grava um evento no banco (veja o OutboxService). Quando o
 * serviço de notificações, do projeto 5, passar a ler esses eventos, esta classe sai.
 */
@Component
class AvisoDeRecebimentoListener {

	private static final Logger LOG = LoggerFactory.getLogger(AvisoDeRecebimentoListener.class);

	private final NotificacaoClient notificacaoClient;

	AvisoDeRecebimentoListener(NotificacaoClient notificacaoClient) {
		this.notificacaoClient = notificacaoClient;
	}

	/**
	 * AFTER_COMMIT: só depois que o dinheiro foi gravado de verdade. Um {@code @EventListener} comum rodaria
	 * antes, e um ROLLBACK deixaria alguém avisado de um dinheiro que nunca chegou.
	 *
	 * <p>{@code @Async}: roda numa thread "avisos-". Quem pagou recebe o 201 sem esperar por isto.
	 */
	@Async("avisosExecutor")
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void aoTransferir(TransferenciaFeitaEvent evento) {
		try {
			notificacaoClient.avisar();
			LOG.info("Aviso da transferência {} enviado", evento.transferenciaId());
		}
		catch (RuntimeException erro) { // tentativas esgotadas ou disjuntor aberto
			LOG.warn("Aviso da transferência {} não enviado: {}", evento.transferenciaId(), erro.getMessage());
		}
	}

}
