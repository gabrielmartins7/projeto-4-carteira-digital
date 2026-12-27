package io.github.gabrielmartins7.carteira.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** O relógio: chama o PublicadorService de tempos em tempos. Desliga com {@code carteira.outbox.ligado=false}. */
@Component
@ConditionalOnBooleanProperty("carteira.outbox.ligado")
class PublicadorJob {

	private static final Logger LOG = LoggerFactory.getLogger(PublicadorJob.class);

	private final PublicadorService publicadorService;

	private final PublicadorProperties publicadorProperties;

	PublicadorJob(PublicadorService publicadorService, PublicadorProperties publicadorProperties) {
		this.publicadorService = publicadorService;
		this.publicadorProperties = publicadorProperties;
	}

	/**
	 * {@code fixedDelay}: conta o intervalo a partir do FIM da rodada anterior, e duas nunca se atropelam.
	 *
	 * <p>Lote cheio = deve haver mais esperando, então segue sem pausa. Sem isto, o teto seria de um lote por
	 * intervalo, e a carteira produz mais do que isso no pico.
	 */
	@Scheduled(fixedDelayString = "${carteira.outbox.intervalo}")
	void publicar() {
		int total = 0;
		int noLote;
		do {
			noLote = publicadorService.publicarLote();
			total += noLote;
		}
		while (noLote == publicadorProperties.lote());
		if (total > 0) {
			LOG.info("{} evento(s) enviado(s) ao RabbitMQ", total);
		}
	}

	/** Todo dia às 3h. Os campos: segundo, minuto, hora, dia, mês, dia da semana. */
	@Scheduled(cron = "0 0 3 * * *")
	void apagarAntigos() {
		LOG.info("{} evento(s) antigo(s) apagado(s) do outbox", publicadorService.apagarAntigos());
	}

}
