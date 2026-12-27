package io.github.gabrielmartins7.carteira.outbox;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.producer.ProducerRecord;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Leva os eventos ao Kafka. As ideias são as mesmas do {@link EventoRabbitClient}, com outros nomes:
 * <pre>
 *                        RabbitMQ                             Kafka
 * para onde vai          exchange + routing key               tópico
 * "guardei"              ack do publisher confirm             resposta do send, com acks=all
 * ninguém recebe         a mensagem é devolvida               não existe: ela fica no tópico, com ou sem leitor
 * destino não existe     exchange inexistente                 tópico inexistente
 * </pre>
 */
@Component
@ConditionalOnProperty(name = "carteira.outbox.broker", havingValue = "kafka")
class EventoKafkaClient implements EventoClient {

	/** O nome diz de quem é o evento. Exemplo: {@code carteira.transferencia.feita}. */
	static final String PREFIXO = "carteira.";

	/** Os headers são o envelope, como no RabbitMQ. O serviço de notificações lê estes nomes. */
	static final String EVENTO_ID = "eventoId";

	static final String RASTREIO_ID = "rastreioId";

	private final KafkaTemplate<String, String> kafkaTemplate;

	private final PublicadorProperties publicadorProperties;

	EventoKafkaClient(KafkaTemplate<String, String> kafkaTemplate, PublicadorProperties publicadorProperties) {
		this.kafkaTemplate = kafkaTemplate;
		this.publicadorProperties = publicadorProperties;
	}

	@Override
	public ResultadoDoEnvioDTO enviar(List<EventoDeSaidaDomain> eventos) {
		String problema = null;
		// O tópico que falhou não é tentado de novo neste lote. Cada tentativa espera até 2 s: 100 seriam 200 s.
		// Os outros tópicos continuam: um evento sem tópico não pode segurar os demais.
		Set<String> topicosComProblema = new HashSet<>();
		Map<EventoDeSaidaDomain, CompletableFuture<?>> enviados = new LinkedHashMap<>(); // mantém a ordem
		for (EventoDeSaidaDomain evento : eventos) {
			String topico = PREFIXO + evento.getTipo();
			if (topicosComProblema.contains(topico)) {
				continue;
			}
			try {
				enviados.put(evento, kafkaTemplate.send(mensagem(topico, evento)));
			}
			catch (KafkaException erro) {
				topicosComProblema.add(topico);
				problema = problema(topico, erro);
			}
		}

		long limite = System.nanoTime() + publicadorProperties.tempoParaConfirmar().toNanos(); // um prazo só para o lote
		List<EventoDeSaidaDomain> confirmados = new ArrayList<>();
		for (Map.Entry<EventoDeSaidaDomain, CompletableFuture<?>> enviado : enviados.entrySet()) {
			try {
				enviado.getValue().get(Math.max(0, limite - System.nanoTime()), TimeUnit.NANOSECONDS);
				confirmados.add(enviado.getKey());
			}
			catch (ExecutionException recusado) {
				problema = problema(PREFIXO + enviado.getKey().getTipo(), recusado);
			}
			catch (TimeoutException semResposta) {
				problema = "o Kafka não confirmou a tempo";
			}
			catch (InterruptedException desligando) {
				Thread.currentThread().interrupt();
				return new ResultadoDoEnvioDTO(confirmados, "a carteira está desligando");
			}
		}
		return new ResultadoDoEnvioDTO(confirmados, problema);
	}

	/** Tópico, chave (decide a partição) e valor. O nulo é a partição: quem escolhe é o Kafka, pela chave. */
	private static ProducerRecord<String, String> mensagem(String topico, EventoDeSaidaDomain evento) {
		ProducerRecord<String, String> mensagem = new ProducerRecord<>(topico, null, evento.getChave(),
				evento.getConteudo());
		// No Kafka, o valor de um header é sempre bytes.
		mensagem.headers().add(EVENTO_ID, evento.getEventoId().toString().getBytes(StandardCharsets.UTF_8));
		if (evento.getRastreioId() != null) {
			mensagem.headers().add(RASTREIO_ID, evento.getRastreioId().toString().getBytes(StandardCharsets.UTF_8));
		}
		return mensagem;
	}

	/**
	 * O nome do erro, e não a mensagem dele. O publicador só escreve no log quando o texto MUDA, e a mensagem do Kafka traz
	 * números que mudam sempre. Exemplo: "Expiring 1 record(s): 4001 ms has passed". Daria uma linha por rodada.
	 */
	private static String problema(String topico, Throwable erro) {
		Throwable raiz = erro;
		while (raiz.getCause() != null) { // o Spring embrulha o erro do Kafka, às vezes duas vezes
			raiz = raiz.getCause();
		}
		return "Kafka fora do ar, ou sem o tópico " + topico + " (" + raiz.getClass().getSimpleName() + ")";
	}

}
