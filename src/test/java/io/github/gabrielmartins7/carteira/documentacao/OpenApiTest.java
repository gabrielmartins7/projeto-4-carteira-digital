package io.github.gabrielmartins7.carteira.documentacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A documentação é uma promessa a quem usa a API. Aqui conferimos se ela é verdade, e se mudou sem ninguém perceber. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiTest {

	/** O contrato combinado com o aplicativo. Fica no Git: toda mudança na API aparece no PR. */
	private static final Path CONTRATO = Path.of("exemplos/openapi.json");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	/**
	 * Cenário: alguém renomeia um campo ou muda um endereço. Esperado: este teste falha e mostra a diferença. Se a
	 * mudança for de propósito, copie {@code target/openapi.json} por cima do contrato e avise quem usa a API.
	 */
	@Test
	void aApiContinuaIgualAoContrato() throws Exception {
		String agora = jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(documentacao())
				.replace("\r\n", "\n") + "\n";
		Files.writeString(Path.of("target/openapi.json"), agora);
		assertThat(agora).as("a API mudou: compare target/openapi.json com " + CONTRATO)
				.isEqualTo(Files.readString(CONTRATO).replace("\r\n", "\n"));
	}

	/** Cenário: chamar tudo sem token. Esperado: só dá 401 no que a documentação diz que exige token. */
	@Test
	void oQueADocumentacaoDizPublicoEPublicoMesmo() throws Exception {
		for (Map.Entry<String, JsonNode> endereco : documentacao().get("paths").properties()) {
			for (Map.Entry<String, JsonNode> operacao : endereco.getValue().properties()) {
				JsonNode seguranca = operacao.getValue().get("security");
				boolean publico = seguranca != null && seguranca.isEmpty(); // vazio = "não precisa de nada"
				int resposta = mockMvc.perform(request(HttpMethod.valueOf(operacao.getKey().toUpperCase(Locale.ROOT)),
						endereco.getKey().replace("{id}", "1"))).andReturn().getResponse().getStatus();
				assertThat(resposta != 401).as(operacao.getKey() + " " + endereco.getKey()).isEqualTo(publico);
			}
		}
	}

	@Test
	void aPaginaAbreSemToken() throws Exception {
		mockMvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
		mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
	}

	private JsonNode documentacao() throws Exception {
		return jsonMapper.readTree(mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn()
				.getResponse().getContentAsString(StandardCharsets.UTF_8));
	}

}
