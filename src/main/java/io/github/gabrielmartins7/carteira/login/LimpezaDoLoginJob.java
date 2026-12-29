package io.github.gabrielmartins7.carteira.login;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Apaga o que já não serve. Sem isto, as duas tabelas do login só cresceriam. */
@Component
class LimpezaDoLoginJob {

	private static final Logger LOG = LoggerFactory.getLogger(LimpezaDoLoginJob.class);

	private final SessaoService sessaoService;

	private final TentativaService tentativaService;

	LimpezaDoLoginJob(SessaoService sessaoService, TentativaService tentativaService) {
		this.sessaoService = sessaoService;
		this.tentativaService = tentativaService;
	}

	/** Todo dia às 4h, uma hora depois da limpeza do outbox. */
	@Scheduled(cron = "0 0 4 * * *")
	void limpar() {
		LOG.info("Limpeza do login: {} sessão(ões) e {} contagem(ns) apagadas", sessaoService.apagarAntigas(),
				tentativaService.apagarVencidas());
	}

}
