package io.github.gabrielmartins7.carteira.outbox;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leva os eventos da tabela {@code evento_de_saida} para o RabbitMQ. */
@Service
public class PublicadorService {

	private static final Logger LOG = LoggerFactory.getLogger(PublicadorService.class);

	private final EventoDeSaidaRepository eventoDeSaidaRepository;

	private final RabbitTemplate rabbitTemplate;

	private final PublicadorProperties publicadorProperties;

	private final Clock clock;

	/** O último problema escrito no log, ou nulo se está tudo bem. Veja {@link #avisarUmaVez}. */
	private volatile String problemaAtual;

	PublicadorService(EventoDeSaidaRepository eventoDeSaidaRepository, RabbitTemplate rabbitTemplate,
			PublicadorProperties publicadorProperties, Clock clock) {
		this.eventoDeSaidaRepository = eventoDeSaidaRepository;
		this.rabbitTemplate = rabbitTemplate;
		this.publicadorProperties = publicadorProperties;
		this.clock = clock;
	}

	/**
	 * Envia um lote, do evento mais antigo para o mais novo, e marca como enviado só o que o RabbitMQ CONFIRMOU.
	 * <pre>
	 * 1. tranca até 100 pendentes       outra cópia da API pula estes e pega os seguintes
	 * 2. envia todos                    sem esperar um por um, que seria lento
	 * 3. espera as confirmações         "guardei em disco" (ack)
	 * 4. marca publicado_em e COMMIT
	 * </pre>
	 *
	 * <p><b>Se cair entre o 3 e o 4</b>, o evento já está na fila, mas o banco não sabe: ele será enviado DE NOVO.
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
		Map<EventoDeSaidaDomain, CorrelationData> enviados = enviar(pendentes);

		// Um prazo só para o lote inteiro: 100 esperas de 5 segundos segurariam a conexão por 8 minutos.
		long limite = System.nanoTime() + publicadorProperties.tempoParaConfirmar().toNanos();
		int confirmados = 0;
		for (Map.Entry<EventoDeSaidaDomain, CorrelationData> enviado : enviados.entrySet()) {
			if (confirmado(enviado.getKey(), enviado.getValue(), limite)) {
				enviado.getKey().marcarPublicado(clock.instant()); // o Hibernate grava no COMMIT
				confirmados++;
			}
		}
		if (confirmados > 0 && confirmados == pendentes.size() && problemaAtual != null) {
			LOG.info("Eventos voltaram a sair para o RabbitMQ");
			problemaAtual = null;
		}
		return confirmados;
	}

	/**
	 * Escreve no log só quando o problema MUDA. O publicador roda a cada segundo: com o RabbitMQ fora por um dia,
	 * seriam 86.400 linhas iguais, e a que importa ficaria escondida no meio.
	 */
	private void avisarUmaVez(String problema) {
		if (!problema.equals(problemaAtual)) {
			LOG.warn("Eventos parados no banco, tentando de novo a cada rodada. Motivo: {}", problema);
			problemaAtual = problema;
		}
	}

	/** Se o RabbitMQ cair no meio, para e devolve só os que chegaram a sair. */
	private Map<EventoDeSaidaDomain, CorrelationData> enviar(List<EventoDeSaidaDomain> pendentes) {
		Map<EventoDeSaidaDomain, CorrelationData> enviados = new LinkedHashMap<>(); // mantém a ordem
		for (EventoDeSaidaDomain evento : pendentes) {
			// A "etiqueta" que liga a confirmação, que chega depois, ao evento que saiu agora.
			CorrelationData etiqueta = new CorrelationData(evento.getEventoId().toString());
			try {
				rabbitTemplate.send(PublicadorConfig.EXCHANGE, evento.getTipo(), mensagem(evento), etiqueta);
			}
			catch (AmqpException erro) {
				avisarUmaVez("RabbitMQ fora do ar (" + erro.getMessage() + ")");
				break;
			}
			enviados.put(evento, etiqueta);
		}
		return enviados;
	}

	/** O conteúdo já é JSON: vai como está, sem converter de novo. */
	private static Message mensagem(EventoDeSaidaDomain evento) {
		return MessageBuilder.withBody(evento.getConteudo().getBytes(StandardCharsets.UTF_8))
				.setContentType(MessageProperties.CONTENT_TYPE_JSON)
				.setMessageId(evento.getEventoId().toString()) // aparece no painel do RabbitMQ
				// "correlation_id" já existe no protocolo, para isto mesmo. Nulo = o campo não vai.
				.setCorrelationId(evento.getRastreioId() == null ? null : evento.getRastreioId().toString())
				.build();
	}

	/**
	 * Duas perguntas diferentes, e as duas precisam de "sim":
	 * <pre>
	 * ack        o RabbitMQ recebeu e guardou?
	 * returned   ele achou alguma fila para esse endereço? Se não, DEVOLVE a mensagem, e mesmo assim manda o ack
	 * </pre>
	 * Olhar só o ack seria o erro da routing key vazia, no painel: "publicado", e a mensagem sumiu.
	 */
	private boolean confirmado(EventoDeSaidaDomain evento, CorrelationData etiqueta, long limite) {
		try {
			boolean guardou = etiqueta.getFuture().get(Math.max(0, limite - System.nanoTime()), TimeUnit.NANOSECONDS)
					.ack();
			if (guardou && etiqueta.getReturned() == null) {
				return true;
			}
			avisarUmaVez(guardou ? "nenhuma fila pediu o tipo " + evento.getTipo() : "o RabbitMQ recusou a mensagem");
		}
		catch (TimeoutException | ExecutionException semResposta) {
			avisarUmaVez("o RabbitMQ não confirmou a tempo");
		}
		catch (InterruptedException desligando) {
			Thread.currentThread().interrupt();
		}
		return false;
	}

	/** Apaga os enviados antigos. Sem isto, a tabela cresceria para sempre. O pendente nunca é apagado. */
	@Transactional
	public int apagarAntigos() {
		Instant antesDe = clock.instant().minus(publicadorProperties.guardarPor());
		return eventoDeSaidaRepository.apagarPublicadosAntesDe(antesDe);
	}

}
