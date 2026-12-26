package io.github.gabrielmartins7.carteira.notificacao;

import io.github.gabrielmartins7.carteira.ClienteHttpFactory;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

/** {@code @EnableAsync} liga o {@code @Async}. Sem ela, a anotação é ignorada, e o aviso seguraria a resposta. */
@Configuration
@EnableAsync
@EnableConfigurationProperties(NotificacaoProperties.class)
class NotificacaoConfig {

	@Bean
	RestClient notificacaoRestClient(NotificacaoProperties propriedades) {
		return ClienteHttpFactory.comLimites(propriedades.tempoParaConectar(), propriedades.tempoParaResponder());
	}

	/**
	 * As threads que mandam avisos: 4 trabalhando e até 1.000 avisos esperando.
	 *
	 * <p>A fila tem limite de propósito. O padrão é sem limite: com o serviço fora por horas, ela cresceria até
	 * acabar a memória e derrubar a API. Cheia, o aviso novo é descartado (com registro no log).
	 */
	@Bean
	ThreadPoolTaskExecutor avisosExecutor() {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix("avisos-"); // aparece no log: fica claro que não é a thread do pedido
		executor.setCorePoolSize(4);
		executor.setMaxPoolSize(4);
		executor.setQueueCapacity(1000);
		// Ao desligar a API, dá até 10 segundos para terminar os avisos que já estão na fila.
		executor.setWaitForTasksToCompleteOnShutdown(true);
		executor.setAwaitTerminationSeconds(10);
		return executor;
	}

}
