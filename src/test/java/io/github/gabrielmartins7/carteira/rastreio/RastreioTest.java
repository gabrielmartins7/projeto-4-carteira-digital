package io.github.gabrielmartins7.carteira.rastreio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.Logado;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** O número do pedido, da resposta HTTP até o log e o evento. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class RastreioTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ContasDeTeste contasDeTeste;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	/** O mesmo número em três lugares: na resposta, no log e no evento que vai para o RabbitMQ. */
	@Test
	void oNumeroDoPedidoVaiParaALinhaDoLogEParaOEvento(CapturedOutput log) throws Exception {
		long ana = contasDeTeste.comum("100");
		long beto = contasDeTeste.comum("0");

		String rastreioId = mockMvc.perform(post("/transfer").with(Logado.como(ana))
				.header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
				.content("{ \"value\": 30, \"payer\": %d, \"payee\": %d }".formatted(ana, beto)))
				.andExpect(status().isCreated()).andReturn().getResponse().getHeader("X-Rastreio-Id");

		assertThat(jdbcTemplate.queryForObject(
				"SELECT rastreio_id::text FROM evento_de_saida WHERE (conteudo->>'recebedorId')::bigint = ?", String.class,
				beto)).isEqualTo(rastreioId);
		assertThat(log.toString().lines().filter(linha -> linha.contains(" feita")))
				.singleElement().asString().contains("[" + rastreioId + "]");
		assertThat(MDC.get("rastreioId")).as("a thread não pode levar o número para o próximo pedido").isNull();
	}

	/** Sem login, o pedido para antes do controller. Mesmo assim, tem número, e o que veio de fora é ignorado. */
	@Test
	void pedidoRecusadoTambemTemNumero() throws Exception {
		String rastreioId = mockMvc.perform(get("/usuarios/1").header("X-Rastreio-Id", "inventado"))
				.andExpect(status().isUnauthorized()).andReturn().getResponse().getHeader("X-Rastreio-Id");
		assertThat(UUID.fromString(rastreioId)).isNotNull();
	}

}
