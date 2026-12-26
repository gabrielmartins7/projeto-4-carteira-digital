package io.github.gabrielmartins7.carteira.transferencia;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;

import io.github.gabrielmartins7.carteira.AoMesmoTempo;
import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.Logado;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.conta.ContaService;
import io.github.gabrielmartins7.carteira.conta.DepositoDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Repetir o mesmo pedido não pode mover dinheiro duas vezes. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
@AutoConfigureMockMvc
class IdempotenciaTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private ContaService contaService;

	@Autowired
	private ContasDeTeste contasDeTeste;

	/**
	 * Cenário: a resposta se perdeu, e o aplicativo mandou o pedido de novo com a mesma chave.
	 * Esperado: a mesma resposta, letra por letra, o header avisando da repetição e um pagamento só.
	 */
	@Test
	void repetirOPedidoDevolveOMesmoComprovante() throws Exception {
		long ana = contasDeTeste.comum("100");
		long beto = contasDeTeste.comum("0");
		String chave = UUID.randomUUID().toString();

		String original = transferir(chave, "30", ana, beto).andExpect(status().isCreated())
				.andExpect(header().doesNotExist("Idempotent-Replayed"))
				.andReturn().getResponse().getContentAsString();
		// 30.00 e 30 são o mesmo valor: escrever diferente não faz dele outro pagamento.
		String repetida = transferir(chave, "30.00", ana, beto).andExpect(status().isCreated())
				.andExpect(header().string("Idempotent-Replayed", "true"))
				.andReturn().getResponse().getContentAsString();

		assertThat(repetida).isEqualTo(original);
		assertThat(contasDeTeste.recebidas(beto)).isEqualTo(1);
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("70");
		assertThat(contasDeTeste.divergencias(ana, beto)).isEmpty();
	}

	/**
	 * Cenário: a repetição chega quando o saldo já acabou, por causa do próprio pagamento.
	 * Esperado: o comprovante. Responder "saldo insuficiente" faria a Ana achar que não pagou.
	 */
	@Test
	void repeticaoFuncionaMesmoComSaldoZerado() throws Exception {
		long ana = contasDeTeste.comum("30");
		long beto = contasDeTeste.comum("0");
		String chave = UUID.randomUUID().toString();
		transferir(chave, "30", ana, beto).andExpect(status().isCreated());
		transferir(chave, "30", ana, beto).andExpect(status().isCreated());
		assertThat(contasDeTeste.recebidas(beto)).isEqualTo(1);
	}

	/** Cenário: 50 cópias do mesmo pedido AO MESMO TEMPO. Esperado: um pagamento, e as 50 recebem o mesmo id. */
	@Test
	void copiasSimultaneasPagamUmaVezSo() throws Exception {
		long ana = contasDeTeste.comum("100");
		long beto = contasDeTeste.comum("0");
		PedidoDeTransferenciaDTO pedido = new PedidoDeTransferenciaDTO(new BigDecimal("1"), ana, beto);
		UUID chave = UUID.randomUUID();
		Set<Long> ids = ConcurrentHashMap.newKeySet(); // conjunto que aceita várias threads

		Callable<Boolean> copia = () -> {
			ResultadoDaTransferenciaDTO resultado = transferenciaService.transferir(pedido, chave);
			ids.add(resultado.comprovante().id());
			return !resultado.repetida();
		};
		int feitasDeVerdade = AoMesmoTempo.contarAceitas(Collections.nCopies(50, copia));

		assertThat(feitasDeVerdade).isEqualTo(1);
		assertThat(ids).hasSize(1);
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("99");
		assertThat(contasDeTeste.divergencias(ana, beto)).isEmpty();
	}

	/** Cenário: mesma chave com outro valor ou outra pessoa. Esperado: 422, porque é defeito de quem chama. */
	@Test
	void mesmaChaveComOutroPedidoERecusada() throws Exception {
		long ana = contasDeTeste.comum("100");
		long beto = contasDeTeste.comum("0");
		String chave = UUID.randomUUID().toString();
		transferir(chave, "10", ana, beto).andExpect(status().isCreated());

		transferir(chave, "11", ana, beto).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.erros['Idempotency-Key']").value("chave já usada em outra transferência"));
		transferir(chave, "10", ana, contasDeTeste.comum("0")).andExpect(status().isUnprocessableContent());
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("90");
	}

	/** Cenário: pagar R$ 10 duas vezes de propósito (dois cafés). Esperado: chaves diferentes, dois pagamentos. */
	@Test
	void chavesDiferentesSaoPagamentosDiferentes() throws Exception {
		long ana = contasDeTeste.comum("100");
		long loja = contasDeTeste.lojista("0");
		transferir(UUID.randomUUID().toString(), "10", ana, loja).andExpect(status().isCreated());
		transferir(UUID.randomUUID().toString(), "10", ana, loja).andExpect(status().isCreated());
		assertThat(contasDeTeste.saldo(loja)).isEqualByComparingTo("20");
	}

	@Test
	void aChaveValePorPagador() throws Exception {
		long beto = contasDeTeste.comum("0");
		String chave = UUID.randomUUID().toString();
		transferir(chave, "10", contasDeTeste.comum("10"), beto).andExpect(status().isCreated());
		transferir(chave, "10", contasDeTeste.comum("10"), beto).andExpect(status().isCreated())
				.andExpect(header().doesNotExist("Idempotent-Replayed"));
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("20");
	}

	/** Cenário: recusado por falta de saldo; ela deposita e repete. Esperado: agora vai, com a mesma chave. */
	@Test
	void pedidoRecusadoNaoGastaAChave() throws Exception {
		long ana = contasDeTeste.comum("0");
		long beto = contasDeTeste.comum("0");
		String chave = UUID.randomUUID().toString();
		transferir(chave, "10", ana, beto).andExpect(status().isUnprocessableContent());
		contaService.depositar(ana, new DepositoDTO(new BigDecimal("10")));
		transferir(chave, "10", ana, beto).andExpect(status().isCreated())
				.andExpect(header().doesNotExist("Idempotent-Replayed"));
	}

	@Test
	void semChaveOuComChaveInvalidaE400() throws Exception {
		long ana = contasDeTeste.comum("10");
		long beto = contasDeTeste.comum("0");
		mockMvc.perform(post("/transfer").with(Logado.como(ana)).contentType(MediaType.APPLICATION_JSON)
				.content(corpo("1", ana, beto)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erros['Idempotency-Key']").value("header obrigatório"));
		transferir("abc", "1", ana, beto).andExpect(status().isBadRequest());
		assertThat(contasDeTeste.recebidas(beto)).isZero();
	}

	private ResultActions transferir(String chave, String valor, long pagador, long recebedor) throws Exception {
		return mockMvc.perform(post("/transfer").with(Logado.como(pagador)).header("Idempotency-Key", chave)
				.contentType(MediaType.APPLICATION_JSON).content(corpo(valor, pagador, recebedor)));
	}

	private static String corpo(String valor, long pagador, long recebedor) {
		return "{ \"value\": %s, \"payer\": %d, \"payee\": %d }".formatted(valor, pagador, recebedor);
	}

}
