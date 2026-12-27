package io.github.gabrielmartins7.carteira.outbox;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leva os eventos da tabela {@code evento_de_saida} para o RabbitMQ ou o Kafka. */
@Service
public class PublicadorService {

	private static final Logger LOG = LoggerFactory.getLogger(PublicadorService.class);

	private final EventoDeSaidaRepository eventoDeSaidaRepository;

	private final EventoClient eventoClient;

	private final PublicadorProperties publicadorProperties;

	private final Clock clock;

	/** O último problema escrito no log, ou nulo se está tudo bem. Veja {@link #avisarUmaVez}. */
	private volatile String problemaAtual;

	PublicadorService(EventoDeSaidaRepository eventoDeSaidaRepository, EventoClient eventoClient,
			PublicadorProperties publicadorProperties, Clock clock) {
		this.eventoDeSaidaRepository = eventoDeSaidaRepository;
		this.eventoClient = eventoClient;
		this.publicadorProperties = publicadorProperties;
		this.clock = clock;
	}

	/**
	 * Envia um lote, do evento mais antigo para o mais novo, e marca como enviado só o que o broker CONFIRMOU.
	 * <pre>
	 * 1. tranca até 100 pendentes       outra cópia da API pula estes e pega os seguintes
	 * 2. envia todos                    sem esperar um por um, que seria lento
	 * 3. espera as confirmações         "guardei em disco" (ack)
	 * 4. marca publicado_em e COMMIT
	 * </pre>
	 *
	 * <p><b>Se cair entre o 3 e o 4</b>, o evento já foi entregue, mas o banco não sabe: ele será enviado DE NOVO.
	 * É a entrega "pelo menos uma vez". A outra opção seria marcar antes de enviar, e aí uma queda PERDERIA o
	 * evento. Entre repetir e perder, repetimos: quem recebe reconhece a cópia pelo eventoId.
	 *
	 * <p><b>Falar com outro sistema dentro da transação?</b> Na transferência, evitamos isso, porque a conta da
	 * pessoa ficaria trancada. Aqui só ficam trancadas linhas desta tabela, que ninguém espera, e uma conexão.
	 *
	 * @return quantos foram confirmados
	 */
	@Transactional
	public int publicarLote() {
		List<EventoDeSaidaDomain> pendentes = eventoDeSaidaRepository.trancarPendentes(publicadorProperties.lote());
		if (pendentes.isEmpty()) {
			return 0;
		}
		ResultadoDoEnvioDTO resultado = eventoClient.enviar(pendentes);
		resultado.confirmados().forEach(evento -> evento.marcarPublicado(clock.instant())); // o Hibernate grava no COMMIT
		if (resultado.problema() != null) {
			avisarUmaVez(resultado.problema());
		}
		else if (problemaAtual != null) {
			LOG.info("Eventos voltaram a sair");
			problemaAtual = null;
		}
		return resultado.confirmados().size();
	}

	/**
	 * Escreve no log só quando o problema MUDA. O publicador roda a cada segundo: com o broker fora por um dia,
	 * seriam 86.400 linhas iguais, e a que importa ficaria escondida no meio.
	 */
	private void avisarUmaVez(String problema) {
		if (!problema.equals(problemaAtual)) {
			LOG.warn("Eventos parados no banco, tentando de novo a cada rodada. Motivo: {}", problema);
			problemaAtual = problema;
		}
	}

	/** Apaga os enviados antigos. Sem isto, a tabela cresceria para sempre. O pendente nunca é apagado. */
	@Transactional
	public int apagarAntigos() {
		Instant antesDe = clock.instant().minus(publicadorProperties.guardarPor());
		return eventoDeSaidaRepository.apagarPublicadosAntesDe(antesDe);
	}

}
