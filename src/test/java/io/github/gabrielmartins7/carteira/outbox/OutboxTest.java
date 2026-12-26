package io.github.gabrielmartins7.carteira.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.ServidorFalso;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import io.github.gabrielmartins7.carteira.notificacao.NotificadorFalso;
import io.github.gabrielmartins7.carteira.transferencia.PedidoDeTransferenciaDTO;
import io.github.gabrielmartins7.carteira.transferencia.TransferenciaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;

/** O dinheiro e o evento andam juntos: ou ficam os dois no banco, ou nenhum. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest(properties = "resilience4j.retry.instances.notificacao.wait-duration=20ms")
@ExtendWith(OutputCaptureExtension.class)
class OutboxTest {

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private OutboxService outboxService;

	/** O repository de verdade, mas que o teste pode mandar falhar. */
	@MockitoSpyBean
	private EventoDeSaidaRepository eventoDeSaidaRepository;

	@Autowired
	private NotificadorFalso notificadorFalso;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ContasDeTeste contasDeTeste;

	private long ana;

	private long beto;

	@BeforeEach
	void preparar() {
		notificadorFalso.voltarAoNormal();
		ana = contasDeTeste.comum("100");
		beto = contasDeTeste.comum("0");
	}

	/** Os nomes dos campos são o contrato com o serviço de notificações: mudar um deles tem que quebrar aqui. */
	@Test
	void transferenciaGravaUmEventoPendente() {
		transferir("30", UUID.randomUUID());

		assertThat(eventosPara(beto)).singleElement().satisfies(evento -> {
			assertThat(evento).containsEntry("tipo", "transferencia.feita").containsEntry("publicado_em", null)
					.containsEntry("valor", "30.00");
			assertThat(evento.get("campos").toString()).isEqualTo("eventoId,ocorridaEm,recebedorId,transferenciaId,valor");
			// Data em texto, no padrão ISO. Como número, cada linguagem leria de um jeito.
			assertThat(evento.get("ocorrida_em").toString()).matches("\\d{4}-\\d{2}-\\d{2}T.*Z");
			assertThat(evento.get("evento_id").toString()).isEqualTo(evento.get("id_no_json"));
		});
	}

	/** Cenário: clique duplo. Esperado: um pagamento e um evento só. */
	@Test
	void pedidoRepetidoNaoGravaOutroEvento() {
		UUID chave = UUID.randomUUID();
		transferir("30", chave);
		transferir("30", chave);
		assertThat(eventosPara(beto)).hasSize(1);
	}

	/** Cenário: sem saldo. Esperado: nada de "transferência feita" para o que não foi feito. */
	@Test
	void transferenciaRecusadaNaoGravaEvento() {
		assertThatThrownBy(() -> transferir("500", UUID.randomUUID())).isInstanceOf(RegraVioladaException.class);
		assertThat(eventosPara(beto)).isEmpty();
	}

	/** Cenário: gravar o evento falha. Esperado: o dinheiro, que já tinha sido movido na transação, volta. */
	@Test
	void seOEventoNaoGravaODinheiroVolta() {
		doThrow(new IllegalStateException("falha provocada")).when(eventoDeSaidaRepository).save(any());

		assertThatThrownBy(() -> transferir("30", UUID.randomUUID())).hasMessage("falha provocada");

		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("0");
		assertThat(contasDeTeste.recebidas(beto)).isZero();
	}

	/** Gravar fora de uma transação separaria o evento do dinheiro. Tem que dar erro, e não funcionar. */
	@Test
	void gravarSemTransacaoDaErro() {
		assertThatThrownBy(() -> outboxService.gravar(UUID.randomUUID(), "teste", Map.of()))
				.isInstanceOf(IllegalTransactionStateException.class);
	}

	/** O motivo do outbox: o caminho antigo desiste do aviso, e o evento continua guardado, esperando. */
	@Test
	void avisoPerdidoContinuaNoOutbox(CapturedOutput log) {
		notificadorFalso.fazer(conversa -> ServidorFalso.responder(conversa, 504, ""));

		transferir("30", UUID.randomUUID());

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(log).contains("não enviado"));
		assertThat(eventosPara(beto)).singleElement()
				.satisfies(evento -> assertThat(evento).containsEntry("publicado_em", null));
	}

	private void transferir(String valor, UUID chave) {
		transferenciaService.transferir(new PedidoDeTransferenciaDTO(new BigDecimal(valor), ana, beto), chave);
	}

	private List<Map<String, Object>> eventosPara(long recebedorId) {
		return jdbcTemplate.queryForList("""
				SELECT evento_id, tipo, publicado_em, conteudo->>'valor' AS valor,
				       conteudo->>'eventoId' AS id_no_json, conteudo->>'ocorridaEm' AS ocorrida_em,
				       (SELECT string_agg(campo, ',' ORDER BY campo) FROM jsonb_object_keys(conteudo) campo) AS campos
				FROM evento_de_saida WHERE (conteudo->>'recebedorId')::bigint = ?""", recebedorId);
	}

}
