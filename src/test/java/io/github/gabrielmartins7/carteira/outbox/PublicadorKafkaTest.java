package io.github.gabrielmartins7.carteira.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.github.dockerjava.api.DockerClient;
import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.transferencia.PedidoDeTransferenciaDTO;
import io.github.gabrielmartins7.carteira.transferencia.TransferenciaService;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import org.testcontainers.kafka.KafkaContainer;

/** O mesmo publicador do {@link PublicadorTest}, com o Kafka no lugar do RabbitMQ. */
@Import({TestcontainersConfiguration.class, KafkaDeTesteConfig.class, ContasDeTeste.class})
@SpringBootTest(properties = "carteira.outbox.broker=kafka")
@ExtendWith(OutputCaptureExtension.class)
class PublicadorKafkaTest {

	@Autowired
	private PublicadorService publicadorService;

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private ConsumerFactory<String, String> consumerFactory;

	@Autowired
	private KafkaContainer kafkaContainer;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ContasDeTeste contasDeTeste;

	/** Lê o tópico a partir do que chegar depois do início de cada teste. */
	private Consumer<String, String> leitor;

	@BeforeEach
	void preparar() {
		jdbcTemplate.update("DELETE FROM evento_de_saida");
		leitor = consumerFactory.createConsumer("teste", "");
		List<TopicPartition> particoes = Stream.of(0, 1, 2)
				.map(numero -> new TopicPartition(KafkaDeTesteConfig.TOPICO, numero)).toList();
		leitor.assign(particoes);
		leitor.seekToEnd(particoes);
		particoes.forEach(leitor::position); // o seekToEnd só vale na próxima leitura; isto o faz valer já
	}

	@AfterEach
	void fechar() {
		leitor.close();
	}

	/** O caminho inteiro: paga, publica e lê do tópico o mesmo JSON que está no banco, com a chave e o envelope. */
	@Test
	void transferenciaChegaNoTopico() {
		long recebedor = transferir();
		UUID rastreioId = UUID.randomUUID();
		jdbcTemplate.update("UPDATE evento_de_saida SET rastreio_id = ?", rastreioId);

		assertThat(publicadorService.publicarLote()).isEqualTo(1);

		ConsumerRecord<String, String> mensagem = ler(1).getFirst();
		assertThat(mensagem.key()).isEqualTo(Long.toString(recebedor));
		assertThat(mensagem.value())
				.isEqualTo(jdbcTemplate.queryForObject("SELECT conteudo::text FROM evento_de_saida", String.class));
		assertThat(header(mensagem, "eventoId"))
				.isEqualTo(jdbcTemplate.queryForObject("SELECT evento_id::text FROM evento_de_saida", String.class));
		assertThat(header(mensagem, "rastreioId")).isEqualTo(rastreioId.toString());
		assertThat(publicadorService.publicarLote()).as("o já enviado não sai de novo").isZero();
	}

	/** Cenário: 20 pessoas, com 5 eventos cada, misturados. Esperado: cada uma numa partição só, e em ordem. */
	@Test
	void mesmaChaveFicaNaMesmaParticaoEEmOrdem() {
		for (int numero = 1; numero <= 5; numero++) {
			for (int pessoa = 1; pessoa <= 20; pessoa++) {
				inserir("transferencia.feita", Integer.toString(pessoa), "{\"numero\": " + numero + "}");
			}
		}

		assertThat(publicadorService.publicarLote()).isEqualTo(100);

		List<ConsumerRecord<String, String>> mensagens = ler(100);
		Set<Integer> usadas = new HashSet<>();
		for (int pessoa = 1; pessoa <= 20; pessoa++) {
			String chave = Integer.toString(pessoa);
			List<ConsumerRecord<String, String>> dela = mensagens.stream().filter(m -> chave.equals(m.key())).toList();
			assertThat(dela).extracting(ConsumerRecord::partition).containsOnly(dela.getFirst().partition());
			assertThat(dela).extracting(ConsumerRecord::value).containsExactly("{\"numero\": 1}", "{\"numero\": 2}",
					"{\"numero\": 3}", "{\"numero\": 4}", "{\"numero\": 5}");
			usadas.add(dela.getFirst().partition());
		}
		assertThat(usadas).as("as pessoas se espalham pelas três").hasSize(3);
	}

	/** Cenário: Kafka travado. Esperado: o dinheiro anda, o evento espera no banco e sai quando ele volta. */
	@Test
	void kafkaForaNaoPerdeEvento(CapturedOutput log) {
		DockerClient docker = kafkaContainer.getDockerClient();
		docker.pauseContainerCmd(kafkaContainer.getContainerId()).exec();
		try {
			transferir();
			assertThat(publicadorService.publicarLote()).isZero();
			assertThat(publicadorService.publicarLote()).isZero();
			assertThat(tiposPendentes()).hasSize(1);
			assertThat(log).as("nada da transferência vai para o log").doesNotContain("\"valor\"");
			assertThat(log).as("duas rodadas, um aviso só").containsOnlyOnce("Eventos parados no banco");
		}
		finally {
			docker.unpauseContainerCmd(kafkaContainer.getContainerId()).exec();
		}

		assertThat(publicadorService.publicarLote()).isEqualTo(1);
		assertThat(ler(1)).isNotEmpty();
		assertThat(log).contains("Eventos voltaram a sair");
	}

	/** Cenário: 50 eventos sem tópico na frente de um bom. Esperado: o bom sai logo, e os 50 continuam pendentes. */
	@Test
	void eventoSemTopicoNaoSeguraOsOutros() {
		for (int i = 0; i < 50; i++) {
			inserir("tipo.que.ninguem.criou", "1", "{}");
		}
		inserir("transferencia.feita", "1", "{}");

		long inicio = System.nanoTime();
		assertThat(publicadorService.publicarLote()).isEqualTo(1);

		assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(8));
		assertThat(tiposPendentes()).hasSize(50).containsOnly("tipo.que.ninguem.criou");
	}

	private long transferir() {
		long recebedor = contasDeTeste.comum("0");
		transferenciaService.transferir(
				new PedidoDeTransferenciaDTO(new BigDecimal("30"), contasDeTeste.comum("100"), recebedor),
				UUID.randomUUID());
		return recebedor;
	}

	private void inserir(String tipo, String chave, String conteudo) {
		jdbcTemplate.update("INSERT INTO evento_de_saida (evento_id, tipo, chave, conteudo, criado_em) "
				+ "VALUES (gen_random_uuid(), ?, ?, ?::jsonb, now())", tipo, chave, conteudo);
	}

	private List<String> tiposPendentes() {
		return jdbcTemplate.queryForList("SELECT tipo FROM evento_de_saida WHERE publicado_em IS NULL", String.class);
	}

	/** Lê até ter pelo menos esta quantidade, ou até 10 segundos. */
	private List<ConsumerRecord<String, String>> ler(int quantas) {
		List<ConsumerRecord<String, String>> lidas = new ArrayList<>();
		for (int i = 0; i < 20 && lidas.size() < quantas; i++) {
			leitor.poll(Duration.ofMillis(500)).forEach(lidas::add);
		}
		assertThat(lidas).hasSizeGreaterThanOrEqualTo(quantas);
		return lidas;
	}

	private static String header(ConsumerRecord<String, String> mensagem, String nome) {
		return new String(mensagem.headers().lastHeader(nome).value(), StandardCharsets.UTF_8);
	}

}
