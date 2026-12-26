package io.github.gabrielmartins7.carteira.outbox;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/** Um RabbitMQ de verdade, só para os testes do publicador. Os outros não precisam e ficam mais rápidos sem ele. */
@TestConfiguration(proxyBeanMethods = false)
class RabbitDeTesteConfig {

	static final String FILA = "teste.transferencia-feita";

	@Bean
	@ServiceConnection
	RabbitMQContainer rabbitContainer() {
		return new RabbitMQContainer(DockerImageName.parse("rabbitmq:4.4-management"));
	}

	/** Faz o papel da fila do serviço de notificações. */
	@Bean
	Queue filaDeTeste() {
		return QueueBuilder.durable(FILA).quorum().build();
	}

	@Bean
	Binding ligacaoDeTeste(Queue filaDeTeste, TopicExchange carteiraExchange) {
		return BindingBuilder.bind(filaDeTeste).to(carteiraExchange).with("transferencia.feita");
	}

}
