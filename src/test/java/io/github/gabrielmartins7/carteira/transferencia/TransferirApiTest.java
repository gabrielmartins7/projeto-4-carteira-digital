package io.github.gabrielmartins7.carteira.transferencia;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.Logado;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Depósito e transferência, UM PEDIDO POR VEZ. Tudo aqui passava também na versão ingênua, com
 * defeito: quem prova que o sistema aguenta pedidos simultâneos é o {@link TransferenciasSimultaneasTest}.
 */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
@AutoConfigureMockMvc
class TransferirApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ContasDeTeste contasDeTeste;

	@Test
	void transfereEntreUsuarios() throws Exception {
		long ana = contasDeTeste.comum("100.00");
		long beto = contasDeTeste.comum("5.50");

		transferir("30.25", ana, beto).andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.value").value(30.25))
				.andExpect(jsonPath("$.payer").value(ana))
				.andExpect(jsonPath("$.payee").value(beto));

		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("69.75");
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("35.75");
	}

	/** Cenário: gasta exatamente tudo e depois tenta mais 1 centavo. Esperado: 201, e depois 422 sem mexer em nada. */
	@Test
	void podeZerarOSaldoMasNaoPassarDele() throws Exception {
		long ana = contasDeTeste.comum("100.00");
		long loja = contasDeTeste.lojista("0");

		transferir("100", ana, loja).andExpect(status().isCreated());
		transferir("0.01", ana, loja).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.erros.value").value("saldo insuficiente"));

		assertThat(contasDeTeste.saldo(ana)).isZero();
		assertThat(contasDeTeste.saldo(loja)).isEqualByComparingTo("100");
		assertThat(contasDeTeste.recebidas(loja)).isEqualTo(1);
	}

	@Test
	void lojistaSoRecebe() throws Exception {
		long loja = contasDeTeste.lojista("100");
		transferir("10", loja, contasDeTeste.comum("0")).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.erros.payer").value("lojista só recebe transferências"));
		assertThat(contasDeTeste.saldo(loja)).isEqualByComparingTo("100");
	}

	@Test
	void pessoasErradas() throws Exception {
		long ana = contasDeTeste.comum("100");
		transferir("10", ana, ana).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.erros.payee").value("não é possível transferir para si mesmo"));
		transferir("10", ana, 999999).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.erros.payee").value("usuário não existe"));
		transferir("10", 999999, ana).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.erros.payer").value("usuário não existe"));
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
	}

	/** Cenário: valores que não são dinheiro. O -10 é o mais perigoso: TIRARIA dinheiro de quem "recebe". */
	@ParameterizedTest
	@ValueSource(strings = {"-10", "0", "0.005", "12345678901", "null", "\"abc\""})
	void valorInvalido(String valor) throws Exception {
		long ana = contasDeTeste.comum("100");
		long beto = contasDeTeste.comum("100");
		transferir(valor, ana, beto).andExpect(status().isBadRequest()).andExpect(jsonPath("$.erros.value").exists());
		depositar(valor, ana).andExpect(status().isBadRequest()).andExpect(jsonPath("$.erros.valor").exists());
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("100");
	}

	@Test
	void deposita() throws Exception {
		long ana = contasDeTeste.comum("0.10");
		depositar("0.20", ana).andExpect(status().isOk()).andExpect(jsonPath("$.saldo").value(0.30));
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("0.30");
		depositar("1", 999999).andExpect(status().isNotFound());
	}

	private ResultActions transferir(String valor, long pagador, long recebedor) throws Exception {
		return mockMvc.perform(post("/transfer").with(Logado.como(pagador))
				.header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content("""
				{ "value": %s, "payer": %d, "payee": %d }""".formatted(valor, pagador, recebedor)));
	}

	private ResultActions depositar(String valor, long usuario) throws Exception {
		return mockMvc.perform(post("/usuarios/" + usuario + "/depositos").with(Logado.como(usuario))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{ \"valor\": " + valor + " }"));
	}

}
