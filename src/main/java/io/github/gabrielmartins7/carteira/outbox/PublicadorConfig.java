package io.github.gabrielmartins7.carteira.outbox;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.support.ProducerListener;
import org.springframework.scheduling.annotation.EnableScheduling;

/** {@code @EnableScheduling} liga o {@code @Scheduled}. Sem ela, a anotação é ignorada, e nada seria enviado. */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(PublicadorProperties.class)
class PublicadorConfig {

	static final String EXCHANGE = "carteira.eventos";

	/**
	 * A "agência dos Correios" dos eventos da carteira. O Spring a cria no RabbitMQ, se ainda não existir.
	 *
	 * <p>A carteira só cria o exchange. A FILA é de quem recebe: o serviço de notificações cria a dele, um
	 * antifraude criaria outra, e a carteira nem precisa saber quantos são.
	 */
	@Bean
	TopicExchange carteiraExchange() {
		return new TopicExchange(EXCHANGE);
	}

	/**
	 * Quem trata as mensagens devolvidas é o PublicadorService. Sem este "não faça nada", o Spring escreveria uma
	 * linha no log por mensagem devolvida, a cada rodada.
	 */
	@Bean
	RabbitTemplateCustomizer semLogPorDevolucao() {
		return rabbitTemplate -> rabbitTemplate.setReturnsCallback(devolvida -> { });
	}

	/**
	 * O mesmo para o Kafka, e aqui importa mais: a cada envio que falha, o padrão do Spring escreve no log a mensagem
	 * INTEIRA, com o valor e os ids da transferência. Este não faz nada.
	 */
	@Bean
	ProducerListener<Object, Object> semConteudoNoLog() {
		return new ProducerListener<>() { };
	}

}
