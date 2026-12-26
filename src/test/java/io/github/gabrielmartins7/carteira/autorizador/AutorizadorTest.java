package io.github.gabrielmartins7.carteira.autorizador;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.zaxxer.hikari.HikariDataSource;
import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.Logado;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.transferencia.PedidoDeTransferenciaDTO;
import io.github.gabrielmartins7.carteira.transferencia.TransferenciaService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** O autorizador diz sim, diz não, demora, cai e responde bobagem. Dinheiro só se move no primeiro caso. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
@AutoConfigureMockMvc
class AutorizadorTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private AutorizadorFalso autorizadorFalso;

	@Autowired
	private HikariDataSource hikariDataSource;

	@Autowired
	private ContasDeTeste contasDeTeste;

	private long ana;

	private long beto;

	private final String chave = UUID.randomUUID().toString();

	@BeforeEach
	void criarContas() {
		ana = contasDeTeste.comum("100");
		beto = contasDeTeste.comum("0");
	}

	@AfterEach
	void voltarAoNormal() {
		autorizadorFalso.voltarAoNormal();
	}

	@Test
	void negadaResponde422() throws Exception {
		autorizadorFalso.sempre(403, AutorizadorFalso.NAO_PODE);
		transferir().andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.erros.autorizacao").value("transferência não autorizada"));
		conferirQueNadaMudou();
	}

	/** Cenário: respostas que não são nem sim nem não. Esperado: 503. A última é a mais traiçoeira: 500 com "true". */
	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '`', value = {
			"500 | erro interno",
			"200 | <html>manutenção</html>",
			"200 | {}",
			"200 | {\"status\":\"success\",\"data\":{}}",
			"403 | {\"mensagem\":\"bloqueado pelo firewall\"}",
			"500 | {\"status\":\"success\",\"data\":{\"authorization\":true}}"})
	void respostaEstranhaNaoAutoriza(int status, String corpo) throws Exception {
		autorizadorFalso.sempre(status, corpo);
		esperar503();
		conferirQueNadaMudou();
	}

	/** Cenário: ele cai no meio da conversa. */
	@Test
	void conexaoCortadaResponde503() throws Exception {
		autorizadorFalso.fazer(conversa -> { }); // fecha sem responder nada
		esperar503();
		conferirQueNadaMudou();
	}

	/** Cenário: ele demora 30 segundos. Esperado: desistimos em 2 ({@code tempo-para-responder}). */
	@Test
	void demoraResponde503SemEsperarParaSempre() throws Exception {
		autorizadorFalso.fazer(conversa -> dormir(30));
		long inicio = System.nanoTime();
		esperar503();
		assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isBetween(Duration.ofSeconds(1), Duration.ofSeconds(6));
		conferirQueNadaMudou();
	}

	/**
	 * Cenário: enquanto o autorizador pensa, espiamos o pool de conexões. Esperado: ZERO em uso.
	 *
	 * <p>Se a pergunta fosse feita dentro da transação, seria 1, e com a conta trancada. Dez pagamentos
	 * esperando ocupariam as 10 conexões, e ninguém mais consultaria nem o próprio saldo.
	 */
	@Test
	void perguntaSemSegurarOBanco() throws Exception {
		AtomicInteger conexoesEmUso = new AtomicInteger(-1);
		autorizadorFalso.fazer(conversa -> {
			conexoesEmUso.set(hikariDataSource.getHikariPoolMXBean().getActiveConnections());
			AutorizadorFalso.responder(conversa, 200, AutorizadorFalso.PODE);
		});
		transferir().andExpect(status().isCreated());
		assertThat(conexoesEmUso).hasValue(0);
	}

	/** Cenário: um dia, alguém chama transferir() de dentro de uma transação. Esperado: erro na hora, sem pergunta. */
	@Test
	void recusaSerChamadoDentroDeUmaTransacao() {
		var pedido = new PedidoDeTransferenciaDTO(new BigDecimal("10"), ana, beto);
		assertThatThrownBy(() -> transactionTemplate.execute(
				transacao -> transferenciaService.transferir(pedido, UUID.randomUUID())))
				.hasMessageContaining("dentro de uma transação");
		assertThat(autorizadorFalso.chamadas).hasValue(0);
	}

	/** Cenário: pagamento já feito, e o autorizador cai. A repetição recebe o comprovante, sem nova pergunta. */
	@Test
	void repeticaoNaoPerguntaDeNovo() throws Exception {
		transferir().andExpect(status().isCreated());
		autorizadorFalso.sempre(500, "");
		transferir().andExpect(status().isCreated()).andExpect(header().string("Idempotent-Replayed", "true"));
		assertThat(autorizadorFalso.chamadas).hasValue(1);
	}

	/** Cenário: falhou porque ele estava fora; depois volta. Esperado: a mesma chave funciona. */
	@Test
	void depoisQueEleVoltaAMesmaChaveFunciona() throws Exception {
		autorizadorFalso.sempre(500, "");
		esperar503();
		autorizadorFalso.voltarAoNormal();
		transferir().andExpect(status().isCreated()).andExpect(header().doesNotExist("Idempotent-Replayed"));
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("10");
	}

	/** Pedido que já sabemos ser impossível nem chega a incomodar o autorizador. */
	@Test
	void pedidoErradoNaoPergunta() throws Exception {
		beto = ana;
		transferir().andExpect(status().isUnprocessableContent());
		assertThat(autorizadorFalso.chamadas).hasValue(0);
	}

	private void esperar503() throws Exception {
		transferir().andExpect(status().isServiceUnavailable())
				.andExpect(header().string("Retry-After", "5"))
				.andExpect(jsonPath("$.detail")
						.value("Não foi possível autorizar a transferência agora. Nada foi alterado; tente de novo"));
	}

	private void conferirQueNadaMudou() {
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
		assertThat(contasDeTeste.saldo(beto)).isZero();
		assertThat(contasDeTeste.recebidas(beto)).isZero();
	}

	private ResultActions transferir() throws Exception {
		return mockMvc.perform(post("/transfer").with(Logado.como(ana)).header("Idempotency-Key", chave)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{ \"value\": 10, \"payer\": %d, \"payee\": %d }".formatted(ana, beto)));
	}

	private static void dormir(int segundos) {
		try {
			Thread.sleep(Duration.ofSeconds(segundos));
		}
		catch (InterruptedException interrompida) {
			Thread.currentThread().interrupt();
		}
	}

}
