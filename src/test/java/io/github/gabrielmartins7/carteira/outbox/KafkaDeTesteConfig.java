package io.github.gabrielmartins7.carteira.outbox;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

/** Um Kafka de verdade, só para o teste do {@link EventoKafkaClient}. */
@TestConfiguration(proxyBeanMethods = false)
class KafkaDeTesteConfig {

	static final String TOPICO = "carteira.transferencia.feita";

	@Bean
	@ServiceConnection
	KafkaContainer kafkaContainer() {
		return new KafkaContainer(DockerImageName.parse("apache/kafka:4.4.0"))
				// O padrão cria sozinho qualquer tópico citado, até o de nome errado, e com uma partição só.
				.withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");
	}

	/** Faz o papel do serviço de notificações, que cria o tópico. */
	@Bean
	NewTopic topicoDeTeste() {
		return TopicBuilder.name(TOPICO).partitions(3).build();
	}

}
