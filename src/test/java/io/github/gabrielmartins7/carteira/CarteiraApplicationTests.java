package io.github.gabrielmartins7.carteira;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Testes da fundação: provam que a API sobe e que o banco está configurado como o resto do projeto supõe.
 * Se um destes falhar, nem adianta olhar os outros.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class CarteiraApplicationTests {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private MockMvc mockMvc;

	/** Cenário: pergunta a versão ao próprio banco. Esperado: algo como "18.1". */
	@Test
	void usaOPostgres18() {
		assertThat(perguntarAoBanco("SHOW server_version")).startsWith("18.");
	}

	/**
	 * Cenário: pergunta o nível de isolamento da conexão. Esperado: read committed.
	 *
	 * <p>Os testes de concorrência da etapa 3 em diante dependem disso. Se alguém mudar o isolamento
	 * no application.properties, este teste avisa antes.
	 */
	@Test
	void cadaTransacaoSoEnxergaOQueJaTeveCommit() {
		assertThat(perguntarAoBanco("SHOW transaction_isolation")).isEqualTo("read committed");
	}

	/** Cenário: pergunta quanto a conexão espera por uma linha travada. Esperado: 5 segundos, e não "para sempre". */
	@Test
	void ninguemEsperaParaSemprePorUmaLinhaTravada() {
		assertThat(perguntarAoBanco("SHOW lock_timeout")).isEqualTo("5s");
	}

	/** Cenário: consulta a saúde da API. Esperado: 200, com o banco UP. */
	@Test
	void healthMostraOBancoNoAr() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.components.db.status").value("UP"));
	}

	/** SHOW é o comando do PostgreSQL que mostra o valor de uma configuração. */
	private String perguntarAoBanco(String comando) {
		return jdbcTemplate.queryForObject(comando, String.class);
	}

}
