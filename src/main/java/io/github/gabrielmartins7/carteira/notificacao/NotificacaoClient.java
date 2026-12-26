package io.github.gabrielmartins7.carteira.notificacao;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Chama o serviço de avisos do desafio do PicPay, que falha em boa parte das vezes, de propósito.
 * <pre>
 * 204   avisou
 * 504   { "status": "error", "message": "The service is not available, try again later" }
 * </pre>
 */
@Component
class NotificacaoClient {

	private final RestClient notificacaoRestClient;

	private final NotificacaoProperties notificacaoProperties;

	NotificacaoClient(RestClient notificacaoRestClient, NotificacaoProperties notificacaoProperties) {
		this.notificacaoRestClient = notificacaoRestClient;
		this.notificacaoProperties = notificacaoProperties;
	}

	/**
	 * Tenta avisar; se todas as tentativas falharem, lança exceção. As duas proteções são do Resilience4j, e os
	 * números delas estão no application.properties, em {@code resilience4j.*.instances.notificacao}.
	 *
	 * <p><b>{@code @Retry}</b> (tentar de novo) resolve a falha PASSAGEIRA:
	 * <pre>
	 * tentativa 1: 504, espera ~0,5 s
	 * tentativa 2: 504, espera ~1 s     a espera dobra, para dar tempo de o serviço se recuperar
	 * tentativa 3: 204, pronto
	 * </pre>
	 *
	 * <p><b>{@code @CircuitBreaker}</b> (disjuntor) resolve a falha DEMORADA. Com o serviço fora, tentar de novo
	 * só piora: ocupa as nossas threads e soterra quem está tentando voltar.
	 * <pre>
	 * FECHADO      tudo passa. 10 falhas seguidas? abre
	 * ABERTO       nem chama: falha na hora, por 10 segundos
	 * MEIO ABERTO  deixa 3 chamadas passarem como teste: alguma deu certo? fecha. Todas falharam? abre de novo
	 * </pre>
	 * O Retry fica por fora do disjuntor: cada tentativa conta como uma chamada.
	 *
	 * <p>Um timeout não prova que o aviso não chegou: tentar de novo pode avisar DUAS vezes. Para um aviso, tudo
	 * bem. Para dinheiro, não: foi por isso que a transferência ganhou o {@code Idempotency-Key}.
	 */
	@Retry(name = "notificacao")
	@CircuitBreaker(name = "notificacao")
	public void avisar() {
		// Sem corpo: o serviço é público, e não mandamos a ele valor, nome nem CPF, nem mesmo fictícios.
		// O retrieve() lança RestClientException em 4xx, 5xx, timeout e conexão recusada.
		notificacaoRestClient.post().uri(notificacaoProperties.url()).retrieve().toBodilessEntity();
	}

}
