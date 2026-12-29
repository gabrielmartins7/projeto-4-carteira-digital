package io.github.gabrielmartins7.carteira.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.Callable;

import io.github.gabrielmartins7.carteira.AoMesmoTempo;
import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Continuar logado, sair, e o que acontece quando alguém copia o token de renovação. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
@AutoConfigureMockMvc
class SessaoApiTest {

	private static final String SENHA = "uma-senha-boa";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private SessaoService sessaoService;

	@Autowired
	private ContasDeTeste contasDeTeste;

	private long ana;

	private String email;

	@BeforeEach
	void criarAna() {
		ana = contasDeTeste.comum("100");
		email = UUID.randomUUID() + "@exemplo.com";
		jdbcTemplate.update("UPDATE usuario SET email = ?, senha_hash = ? WHERE id = ?", email,
				passwordEncoder.encode(SENHA), ana);
	}

	@Test
	void renovaSemPedirASenha() throws Exception {
		String primeiro = renovacao(entrar());
		JsonNode novo = corpo(renovar(primeiro).andExpect(status().isOk()));
		assertThat(renovacao(novo)).isNotEqualTo(primeiro);
		mockMvc.perform(get("/usuarios/" + ana).header("Authorization", "Bearer " + novo.get("token").asString()))
				.andExpect(status().isOk());
		renovar(renovacao(novo)).andExpect(status().isOk()); // e o novo também renova
	}

	/** Cenário: a resposta se perdeu, e o aplicativo repete com o token anterior logo depois. Esperado: funciona. */
	@Test
	void aRespostaPerdidaNaoDerrubaASessao() throws Exception {
		String primeiro = renovacao(entrar());
		renovar(primeiro).andExpect(status().isOk()); // esta resposta "se perdeu"
		String recebido = renovacao(corpo(renovar(primeiro).andExpect(status().isOk())));
		renovar(recebido).andExpect(status().isOk());
	}

	/** Cenário: um minuto depois da troca, alguém usa o token velho. Esperado: 401, e o token novo também morre. */
	@Test
	void tokenCopiadoEncerraASessaoInteira() throws Exception {
		String copiado = renovacao(entrar());
		String daAna = renovacao(corpo(renovar(copiado)));
		passar("1 minute");
		recusada(copiado);
		recusada(daAna);
	}

	/** Cenário: o ladrão usa um token de duas trocas atrás. Esperado: nem dentro da tolerância ele vale. */
	@Test
	void tokenDeDuasTrocasAtrasNaoVale() throws Exception {
		String velho = renovacao(entrar());
		String meio = renovacao(corpo(renovar(velho)));
		String atual = renovacao(corpo(renovar(meio)));
		recusada(velho);
		recusada(atual);
	}

	/** Cenário: repetir sem parar com o token anterior. Esperado: a tolerância acaba mesmo assim. */
	@Test
	void repetirNaoEsticaATolerancia() throws Exception {
		String primeiro = renovacao(entrar());
		renovar(primeiro);
		passar("20 seconds");
		renovar(primeiro).andExpect(status().isOk());
		passar("20 seconds");
		recusada(primeiro);
	}

	@Test
	void sessaoVencidaPedeASenha() throws Exception {
		String token = renovacao(entrar());
		passar("31 days");
		recusada(token);
	}

	@Test
	void sairEncerraSoEsteAparelho() throws Exception {
		String celular = renovacao(entrar());
		String tablet = renovacao(entrar());
		sair(celular).andExpect(status().isNoContent());
		sair(celular).andExpect(status().isNoContent()); // tocar duas vezes não é erro
		sair("qualquer coisa").andExpect(status().isNoContent());
		recusada(celular);
		renovar(tablet).andExpect(status().isOk());
	}

	/** Cenário: alguém sabe o id da sessão, mas não o segredo. Esperado: não consegue derrubar a pessoa. */
	@Test
	void soComOIdNaoDaParaSairPelosOutros() throws Exception {
		String token = renovacao(entrar());
		sair(token.split("\\.")[0] + ".inventado").andExpect(status().isNoContent());
		renovar(token).andExpect(status().isOk());
	}

	@Test
	void sairDeTodosEncerraTodosOsAparelhos() throws Exception {
		JsonNode celular = entrar();
		JsonNode tablet = entrar();
		mockMvc.perform(post("/login/sair-de-todos")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/login/sair-de-todos").header("Authorization", "Bearer " + tablet.get("token").asString()))
				.andExpect(status().isNoContent());
		recusada(renovacao(celular));
		recusada(renovacao(tablet));
	}

	/** Cenário: Ana vira ADMIN com o aplicativo aberto. Esperado: o próximo token já diz ADMIN, sem entrar de novo. */
	@Test
	void aRenovacaoLeOPapelDeNovo() throws Exception {
		String token = renovacao(entrar());
		jdbcTemplate.update("UPDATE usuario SET papel = 'ADMIN' WHERE id = ?", ana);
		String acesso = corpo(renovar(token)).get("token").asString();
		String conteudo = new String(Base64.getUrlDecoder().decode(acesso.split("\\.")[1]), StandardCharsets.UTF_8);
		assertThat(conteudo).contains("\"papel\":\"ADMIN\"");
	}

	/** Cenário: 20 pedidos juntos com o mesmo token. Esperado: a trava os põe em fila, e nenhum dá erro 500. */
	@Test
	void pedidosJuntosNaoSeAtropelam() throws Exception {
		String token = renovacao(entrar());
		Callable<Boolean> pedido = () -> renovar(token).andReturn().getResponse().getStatus() == 200;
		assertThat(AoMesmoTempo.contarAceitas(Collections.nCopies(20, pedido))).isEqualTo(20);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM sessao WHERE usuario_id = ?", Integer.class, ana))
				.isEqualTo(1);
	}

	@Test
	void tokenEstranhoResponde401ENaoDaErro500() throws Exception {
		recusada("isto-nao-e-um-token");
		recusada(".");
		recusada(UUID.randomUUID() + ".segredo");
		renovar("").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erros.tokenDeRenovacao").value("informe o token de renovação"));
	}

	/** Cenário: alguém copia a tabela. Esperado: o segredo não está nela, nem no log. */
	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void oSegredoNaoFicaNoBancoNemNoLog(CapturedOutput log) throws Exception {
		String copiado = renovacao(entrar());
		renovar(copiado);
		passar("1 minute");
		recusada(copiado);
		String segredo = copiado.split("\\.")[1];
		assertThat(jdbcTemplate.queryForList("SELECT * FROM sessao WHERE usuario_id = ?", ana).toString())
				.doesNotContain(segredo);
		assertThat(log.getAll()).contains("sessão do usuário " + ana + " encerrada").doesNotContain(segredo);
	}

	@Test
	void aLimpezaSoApagaOQueAcabou() throws Exception {
		String aberta = renovacao(entrar());
		sair(renovacao(entrar()));
		sessaoService.apagarAntigas();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM sessao WHERE usuario_id = ?", Integer.class, ana))
				.isEqualTo(1);
		renovar(aberta).andExpect(status().isOk());
	}

	/** Faz de conta que o tempo passou: em vez de esperar, empurra as datas da sessão para trás. */
	private void passar(String tempo) {
		jdbcTemplate.update("UPDATE sessao SET renovada_em = renovada_em - ?::interval, "
				+ "expira_em = expira_em - ?::interval WHERE usuario_id = ?", tempo, tempo, ana);
	}

	private void recusada(String token) throws Exception {
		renovar(token).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.detail").value("Sua sessão terminou. Entre de novo"));
	}

	private JsonNode entrar() throws Exception {
		return corpo(mockMvc.perform(post("/login").contentType(MediaType.APPLICATION_JSON)
				.content("{ \"email\": \"%s\", \"senha\": \"%s\" }".formatted(email, SENHA))).andExpect(status().isOk()));
	}

	private ResultActions renovar(String token) throws Exception {
		return comToken("/login/renovar", token);
	}

	private ResultActions sair(String token) throws Exception {
		return comToken("/login/sair", token);
	}

	private ResultActions comToken(String endereco, String token) throws Exception {
		return mockMvc.perform(post(endereco).contentType(MediaType.APPLICATION_JSON)
				.content("{ \"tokenDeRenovacao\": \"%s\" }".formatted(token)));
	}

	private JsonNode corpo(ResultActions resposta) throws Exception {
		return jsonMapper.readTree(resposta.andReturn().getResponse().getContentAsString());
	}

	private static String renovacao(JsonNode corpo) {
		return corpo.get("tokenDeRenovacao").asString();
	}

}
