package io.github.gabrielmartins7.carteira.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.transferencia.PedidoDeTransferenciaDTO;
import io.github.gabrielmartins7.carteira.transferencia.TransferenciaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** Do banco até a fila, com PostgreSQL e RabbitMQ de verdade. */
@Import({TestcontainersConfiguration.class, RabbitDeTesteConfig.class, ContasDeTeste.class})
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class PublicadorTest {

	@Autowired
	private PublicadorService publicadorService;

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private RabbitTemplate rabbitTemplate;

	@Autowired
	private RabbitAdmin rabbitAdmin;

	@Autowired
	private RabbitMQContainer rabbitContainer;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ContasDeTeste contasDeTeste;

	@BeforeEach
	void limpar() {
		rabbitAdmin.initialize(); // garante o exchange e a fila
		rabbitAdmin.purgeQueue(RabbitDeTesteConfig.FILA);
		jdbcTemplate.update("DELETE FROM evento_de_saida");
	}

	/** O caminho inteiro: paga, publica e lê da fila o mesmo JSON que está no banco. */
	@Test
	void transferenciaChegaNaFila() {
		transferir();

		assertThat(publicadorService.publicarLote()).isEqualTo(1);

		Message mensagem = rabbitTemplate.receive(RabbitDeTesteConfig.FILA, 5000);
		assertThat(mensagem).isNotNull();
		assertThat(new String(mensagem.getBody(), StandardCharsets.UTF_8))
				.isEqualTo(jdbcTemplate.queryForObject("SELECT conteudo::text FROM evento_de_saida", String.class));
		assertThat(mensagem.getMessageProperties().getContentType()).isEqualTo("application/json");
		assertThat(mensagem.getMessageProperties().getMessageId())
				.isEqualTo(jdbcTemplate.queryForObject("SELECT evento_id::text FROM evento_de_saida", String.class));
		assertThat(mensagem.getMessageProperties().getCorrelationId()).as("fora de um pedido HTTP, não há número").isNull();
		assertThat(pendentes()).isZero();
		assertThat(publicadorService.publicarLote()).as("o já enviado não sai de novo").isZero();
	}

	/** O número do pedido sai do banco e vai no envelope da mensagem, para o serviço de notificações continuar com ele. */
	@Test
	void mensagemLevaONumeroDoPedido() {
		UUID rastreioId = UUID.randomUUID();
		inserir("transferencia.feita", 1);
		jdbcTemplate.update("UPDATE evento_de_saida SET rastreio_id = ?", rastreioId);

		publicadorService.publicarLote();

		assertThat(rabbitTemplate.receive(RabbitDeTesteConfig.FILA, 5000).getMessageProperties().getCorrelationId())
				.isEqualTo(rastreioId.toString());
	}

	/**
	 * Cenário: RabbitMQ desligado durante uma transferência.
	 * Esperado: o dinheiro anda, o evento espera no banco e sai quando o RabbitMQ volta.
	 */
	@Test
	void rabbitForaNaoPerdeEvento(CapturedOutput log) throws Exception {
		noRabbit("stop_app");
		try {
			transferir();
			for (int rodada = 0; rodada < 3; rodada++) {
				assertThat(publicadorService.publicarLote()).isZero();
			}
			assertThat(pendentes()).isEqualTo(1);
			assertThat(log).as("três rodadas, um aviso só").containsOnlyOnce("Eventos parados no banco");
		}
		finally {
			noRabbit("start_app");
		}

		assertThat(publicadorService.publicarLote()).isEqualTo(1);
		assertThat(rabbitTemplate.receive(RabbitDeTesteConfig.FILA, 5000)).isNotNull();
		assertThat(log).contains("Eventos voltaram a sair");
	}

	/**
	 * Cenário: ninguém criou uma fila para este tipo. O RabbitMQ responde "recebi" e joga fora.
	 * Esperado: o publicador percebe a devolução e não marca como enviado. O evento seguinte sai normalmente.
	 */
	@Test
	void eventoSemFilaContinuaPendente() {
		inserir("tipo.que.ninguem.pediu", 1);
		inserir("transferencia.feita", 1);

		assertThat(publicadorService.publicarLote()).isEqualTo(1);

		assertThat(jdbcTemplate.queryForList("SELECT tipo FROM evento_de_saida WHERE publicado_em IS NULL", String.class))
				.containsExactly("tipo.que.ninguem.pediu");
	}

	/** Cenário: quatro cópias da API publicando 400 eventos ao mesmo tempo. Esperado: cada um sai uma vez só. */
	@Test
	void copiasSimultaneasNaoRepetemEvento() throws Exception {
		inserir("transferencia.feita", 400);

		Callable<Integer> copia = () -> {
			int total = 0;
			for (int noLote; (noLote = publicadorService.publicarLote()) > 0;) {
				total += noLote;
			}
			return total;
		};
		int enviados = 0;
		try (var executor = Executors.newFixedThreadPool(4)) {
			for (var resultado : executor.invokeAll(List.of(copia, copia, copia, copia))) {
				enviados += resultado.get();
			}
		}

		assertThat(enviados).isEqualTo(400);
		List<String> recebidos = new ArrayList<>();
		for (Message m; (m = rabbitTemplate.receive(RabbitDeTesteConfig.FILA)) != null;) {
			recebidos.add(m.getMessageProperties().getMessageId());
		}
		assertThat(recebidos).hasSize(400).doesNotHaveDuplicates();
	}

	/** Cenário: um enviado há 8 dias, um enviado ontem e um pendente há 30. Esperado: só o primeiro é apagado. */
	@Test
	void limpezaApagaSoOsEnviadosAntigos() {
		inserirCom("velho", "now() - interval '8 days'");
		inserirCom("recente", "now() - interval '1 day'");
		inserirCom("pendente", "NULL");

		assertThat(publicadorService.apagarAntigos()).isEqualTo(1);

		assertThat(jdbcTemplate.queryForList("SELECT tipo FROM evento_de_saida ORDER BY id", String.class))
				.containsExactly("recente", "pendente");
	}

	private void transferir() {
		transferenciaService.transferir(new PedidoDeTransferenciaDTO(new BigDecimal("30"), contasDeTeste.comum("100"),
				contasDeTeste.comum("0")), UUID.randomUUID());
	}

	private void inserir(String tipo, int quantos) {
		IntStream.range(0, quantos).forEach(i -> inserirCom(tipo, "NULL"));
	}

	private void inserirCom(String tipo, String publicadoEm) {
		jdbcTemplate.update("INSERT INTO evento_de_saida (evento_id, tipo, conteudo, criado_em, publicado_em) "
				+ "VALUES (gen_random_uuid(), ?, '{}', now() - interval '30 days', " + publicadoEm + ")", tipo);
	}

	private int pendentes() {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM evento_de_saida WHERE publicado_em IS NULL",
				Integer.class);
	}

	private void noRabbit(String comando) throws Exception {
		assertThat(rabbitContainer.execInContainer("rabbitmqctl", comando).getExitCode()).isZero();
	}

}
