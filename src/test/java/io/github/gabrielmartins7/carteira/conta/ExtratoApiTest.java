package io.github.gabrielmartins7.carteira.conta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.Logado;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import io.github.gabrielmartins7.carteira.transferencia.PedidoDeTransferenciaDTO;
import io.github.gabrielmartins7.carteira.transferencia.TransferenciaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** O extrato: cada mudança de saldo deixa uma linha, e nenhuma linha some. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
@AutoConfigureMockMvc
class ExtratoApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ContaService contaService;

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private ContasDeTeste contasDeTeste;

	/** Cenário: deposita 100 e paga 30. Esperado: a linha mais nova primeiro, com sinal, saldo e o outro nome. */
	@Test
	void mostraEntradasESaidas() throws Exception {
		long ana = contasDeTeste.comum("0");
		long beto = contasDeTeste.comum("0");
		jdbcTemplate.update("UPDATE usuario SET nome = 'Ana' WHERE id = ?", ana);
		jdbcTemplate.update("UPDATE usuario SET nome = 'Beto' WHERE id = ?", beto);
		depositar(ana, "100");
		transferir(ana, beto, "30");

		mockMvc.perform(get("/usuarios/" + ana + "/extrato").with(Logado.como(ana))).andExpect(status().isOk())
				.andExpect(jsonPath("$.lancamentos.length()").value(2))
				.andExpect(jsonPath("$.lancamentos[0].tipo").value("TRANSFERENCIA_ENVIADA"))
				.andExpect(jsonPath("$.lancamentos[0].valor").value(-30.0))
				.andExpect(jsonPath("$.lancamentos[0].saldoDepois").value(70.0))
				.andExpect(jsonPath("$.lancamentos[0].pessoa").value("Beto"))
				.andExpect(jsonPath("$.lancamentos[1].tipo").value("DEPOSITO"))
				.andExpect(jsonPath("$.lancamentos[1].saldoDepois").value(100.0))
				.andExpect(jsonPath("$.lancamentos[1].pessoa").isEmpty())
				.andExpect(jsonPath("$.proximo").isEmpty());
		mockMvc.perform(get("/usuarios/" + beto + "/extrato").with(Logado.como(beto)))
				.andExpect(jsonPath("$.lancamentos.length()").value(1))
				.andExpect(jsonPath("$.lancamentos[0].tipo").value("TRANSFERENCIA_RECEBIDA"))
				.andExpect(jsonPath("$.lancamentos[0].valor").value(30.0))
				.andExpect(jsonPath("$.lancamentos[0].pessoa").value("Ana"));
		assertThat(contasDeTeste.divergencias(ana, beto)).isEmpty();
	}

	/** Partidas dobradas: as duas linhas de uma transferência somam zero. */
	@Test
	void asDuasPernasDaTransferenciaSomamZero() {
		long ana = contasDeTeste.comum("100");
		Long id = transferir(ana, contasDeTeste.comum("0"), "12.34");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lancamento WHERE transferencia_id = ?",
				Integer.class, id)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("SELECT sum(valor) FROM lancamento WHERE transferencia_id = ?",
				BigDecimal.class, id)).isZero();
	}

	/** Cenário: transferência recusada. Esperado: nenhuma linha nova, nem no extrato nem em transferencia. */
	@Test
	void pedidoRecusadoNaoDeixaLinha() {
		long ana = contasDeTeste.comum("10");
		long beto = contasDeTeste.comum("0");
		assertThatThrownBy(() -> transferir(ana, beto, "10.01")).isInstanceOf(RegraVioladaException.class);
		assertThat(contaService.extrato(ana, Long.MAX_VALUE, 20).lancamentos()).hasSize(1); // só o saldo inicial
		assertThat(contaService.extrato(beto, Long.MAX_VALUE, 20).lancamentos()).isEmpty();
		assertThat(contasDeTeste.recebidas(beto)).isZero();
	}

	/** Cenário: 5 depósitos, em páginas de 2, e um sexto chega no meio da leitura. Esperado: nada repete nem falta. */
	@Test
	void paginaSemRepetirNemPular() {
		long ana = contasDeTeste.comum("0");
		for (int valor = 1; valor <= 5; valor++) {
			depositar(ana, "" + valor);
		}
		ExtratoDTO primeira = contaService.extrato(ana, Long.MAX_VALUE, 2);
		depositar(ana, "6");
		ExtratoDTO segunda = contaService.extrato(ana, primeira.proximo(), 2);
		ExtratoDTO terceira = contaService.extrato(ana, segunda.proximo(), 2);

		assertThat(primeira.lancamentos()).extracting(item -> item.valor().intValue()).containsExactly(5, 4);
		assertThat(segunda.lancamentos()).extracting(item -> item.valor().intValue()).containsExactly(3, 2);
		assertThat(terceira.lancamentos()).extracting(item -> item.valor().intValue()).containsExactly(1);
		assertThat(terceira.proximo()).isNull();
	}

	@Test
	void pedidosInvalidos() throws Exception {
		mockMvc.perform(get("/usuarios/999999/extrato").with(Logado.como(999999))).andExpect(status().isNotFound());
		long ana = contasDeTeste.comum("0");
		String extrato = "/usuarios/" + ana + "/extrato";
		mockMvc.perform(get(extrato).with(Logado.como(ana))).andExpect(status().isOk()).andExpect(jsonPath("$.lancamentos").isEmpty());
		for (String errado : new String[] {"tamanho=0", "tamanho=101", "tamanho=abc", "antesDe=abc"}) {
			mockMvc.perform(get(extrato + "?" + errado).with(Logado.como(ana))).andExpect(status().isBadRequest());
		}
	}

	/** Cenário: alguém tenta mexer no passado direto no banco. Esperado: o banco recusa. */
	@ParameterizedTest
	@ValueSource(strings = {"UPDATE lancamento SET valor = 1", "DELETE FROM lancamento", "TRUNCATE lancamento",
			"UPDATE transferencia SET valor = 1", "DELETE FROM transferencia"})
	void oPassadoNaoMuda(String comando) {
		assertThatThrownBy(() -> jdbcTemplate.execute(comando)).hasMessageContaining("é só de inclusão");
	}

	/** Prova que a conferência acusa: muda um saldo por fora, sem deixar linha no extrato. */
	@Test
	void aConferenciaAchaSaldoMexidoPorFora() {
		long ana = contasDeTeste.comum("100");
		assertThat(contasDeTeste.divergencias(ana)).isEmpty();
		jdbcTemplate.update("UPDATE conta SET saldo = 1000 WHERE usuario_id = ?", ana);
		assertThat(contasDeTeste.divergencias(ana)).hasSize(1);
	}

	private void depositar(long usuario, String valor) {
		contaService.depositar(usuario, new DepositoDTO(new BigDecimal(valor)));
	}

	private Long transferir(long pagador, long recebedor, String valor) {
		var pedido = new PedidoDeTransferenciaDTO(new BigDecimal(valor), pagador, recebedor);
		return transferenciaService.transferir(pedido, UUID.randomUUID()).comprovante().id();
	}

}
