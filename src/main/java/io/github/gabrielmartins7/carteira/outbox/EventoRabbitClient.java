package io.github.gabrielmartins7.carteira.outbox;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Leva os eventos ao RabbitMQ. É o que já existia no PublicadorService, agora numa classe só dele. */
@Component
@ConditionalOnProperty(name = "carteira.outbox.broker", havingValue = "rabbitmq")
class EventoRabbitClient implements EventoClient {

	private final RabbitTemplate rabbitTemplate;

	private final PublicadorProperties publicadorProperties;

	EventoRabbitClient(RabbitTemplate rabbitTemplate, PublicadorProperties publicadorProperties) {
		this.rabbitTemplate = rabbitTemplate;
		this.publicadorProperties = publicadorProperties;
	}

	@Override
	public ResultadoDoEnvioDTO enviar(List<EventoDeSaidaDomain> eventos) {
		String problema = null;
		Map<EventoDeSaidaDomain, CorrelationData> enviados = new LinkedHashMap<>(); // mantém a ordem
		for (EventoDeSaidaDomain evento : eventos) {
			// A "etiqueta" que liga a confirmação, que chega depois, ao evento que saiu agora.
			CorrelationData etiqueta = new CorrelationData(evento.getEventoId().toString());
			try {
				rabbitTemplate.send(PublicadorConfig.EXCHANGE, evento.getTipo(), mensagem(evento), etiqueta);
			}
			catch (AmqpException erro) { // caiu: os outros teriam o mesmo problema
				problema = "RabbitMQ fora do ar (" + erro.getMessage() + ")";
				break;
			}
			enviados.put(evento, etiqueta);
		}

		// Um prazo só para o lote inteiro: 100 esperas de 5 segundos segurariam a conexão por 8 minutos.
		long limite = System.nanoTime() + publicadorProperties.tempoParaConfirmar().toNanos();
		List<EventoDeSaidaDomain> confirmados = new ArrayList<>();
		for (Map.Entry<EventoDeSaidaDomain, CorrelationData> enviado : enviados.entrySet()) {
			String recusa = problema(enviado.getKey(), enviado.getValue(), limite);
			if (recusa == null) {
				confirmados.add(enviado.getKey());
			}
			else {
				problema = recusa;
			}
		}
		return new ResultadoDoEnvioDTO(confirmados, problema);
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
	 *
	 * @return nulo se as duas respostas foram "sim"
	 */
	private static String problema(EventoDeSaidaDomain evento, CorrelationData etiqueta, long limite) {
		try {
			boolean guardou = etiqueta.getFuture().get(Math.max(0, limite - System.nanoTime()), TimeUnit.NANOSECONDS)
					.ack();
			if (guardou && etiqueta.getReturned() == null) {
				return null;
			}
			return guardou ? "nenhuma fila pediu o tipo " + evento.getTipo() : "o RabbitMQ recusou a mensagem";
		}
		catch (TimeoutException | ExecutionException semResposta) {
			return "o RabbitMQ não confirmou a tempo";
		}
		catch (InterruptedException desligando) {
			Thread.currentThread().interrupt();
			return "a carteira está desligando";
		}
	}

}
