package io.github.gabrielmartins7.carteira.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.usuario.Documentos;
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
import org.springframework.security.oauth2.jose.jws.JwsAlgorithm;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Do e-mail e senha até a conta, com token de verdade, e todas as formas de tentar entrar sem poder. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
@AutoConfigureMockMvc
class LoginApiTest {

	private static final String SENHA = "uma-senha-boa";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private RSAKey chaveDoToken;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private ContasDeTeste contasDeTeste;

	private long ana;

	private long beto;

	private String email;

	@BeforeEach
	void criarContas() {
		ana = contasDeTeste.comum("100");
		beto = contasDeTeste.comum("100");
		email = UUID.randomUUID() + "@exemplo.com";
		jdbcTemplate.update("UPDATE usuario SET email = ?, senha_hash = ? WHERE id = ?", email,
				passwordEncoder.encode(SENHA), ana);
	}

	@Test
	void entraEUsaAPropriaConta() throws Exception {
		String token = tokenDaAna();
		mockMvc.perform(com(token, get("/usuarios/" + ana + "/conta"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.saldo").value(100.0));
		mockMvc.perform(com(token, transferencia(ana, beto))).andExpect(status().isCreated());
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("90");
	}

	/** Cenário: senha errada, e-mail inexistente e senha enorme. Esperado: a MESMA resposta 401 nos três. */
	@Test
	void loginErradoNaoContaOQueEstaErrado() throws Exception {
		String senhaErrada = recusado(email, "outra-senha");
		assertThat(senhaErrada).contains("E-mail ou senha incorretos");
		assertThat(recusado("ninguem@exemplo.com", SENHA)).isEqualTo(senhaErrada);
		assertThat(recusado(email, "x".repeat(200))).isEqualTo(senhaErrada);
	}

	@Test
	void loginSemCamposResponde400() throws Exception {
		mockMvc.perform(post("/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erros.email").value("informe o e-mail"))
				.andExpect(jsonPath("$.erros.senha").value("informe a senha"));
	}

	/** Cenário: ninguém entrou. Esperado: 401 em tudo o que mexe com conta, inclusive num endereço que não existe. */
	@Test
	void semTokenNadaAbre() throws Exception {
		for (MockHttpServletRequestBuilder pedido : List.of(get("/usuarios/" + ana), get("/usuarios/" + ana + "/conta"),
				get("/usuarios/" + ana + "/extrato"), deposito(ana), transferencia(ana, beto), get("/nao-existe"),
				get("/actuator/env"))) {
			mockMvc.perform(pedido).andExpect(status().isUnauthorized())
					.andExpect(header().string("WWW-Authenticate", "Bearer"))
					.andExpect(jsonPath("$.detail").value("Token ausente, vencido ou inválido. Entre em POST /login"));
		}
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
	}

	/** Cenário: Ana entra e troca o número na URL ou o payer no corpo. Esperado: 403, e nenhum dinheiro se move. */
	@Test
	void contaDosOutrosNaoAbre() throws Exception {
		String token = tokenDaAna();
		for (MockHttpServletRequestBuilder pedido : List.of(get("/usuarios/" + beto), get("/usuarios/" + beto + "/conta"),
				get("/usuarios/" + beto + "/extrato"), deposito(beto), transferencia(beto, ana),
				get("/usuarios/999999"))) { // o que não existe responde igual ao que existe
			mockMvc.perform(com(token, pedido)).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.detail").value("Você não tem permissão para isto"));
		}
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("100");
	}

	/** Cenário: Ana troca o "sub" do token dela pelo do Beto e mantém a assinatura. Esperado: 401. */
	@Test
	void tokenAdulteradoNaoVale() throws Exception {
		String[] partes = tokenDaAna().split("\\.");
		String conteudo = new String(Base64.getUrlDecoder().decode(partes[1]), StandardCharsets.UTF_8);
		String trocado = conteudo.replace("\"sub\":\"" + ana + "\"", "\"sub\":\"" + beto + "\"");
		assertThat(trocado).isNotEqualTo(conteudo);
		recusaToken(partes[0] + "." + base64(trocado) + "." + partes[2]);
		// O ataque do "alg: none": diz que não há assinatura e não manda nenhuma.
		recusaToken(base64("{\"alg\":\"none\"}") + "." + base64(trocado) + ".");
	}

	/** Cenário: tokens bem formados, mas vencido, de outro emissor ou assinado com outra chave. */
	@Test
	void tokenVencidoOuDeOutroLugarNaoVale() throws Exception {
		Instant agora = Instant.now();
		aceitaToken(assinar(jwtEncoder, TokenConfig.EMISSOR, agora, agora.plusSeconds(60))); // o molde está certo
		// 2 minutos vencido: passa da tolerância de 60 segundos.
		recusaToken(assinar(jwtEncoder, TokenConfig.EMISSOR, agora.minusSeconds(600), agora.minusSeconds(120)));
		recusaToken(assinar(jwtEncoder, "outro-sistema", agora, agora.plusSeconds(60)));
		JwtEncoder outraChave = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(new RSAKeyGenerator(2048).generate())));
		recusaToken(assinar(outraChave, TokenConfig.EMISSOR, agora, agora.plusSeconds(60)));
		// A chave pública, que qualquer um baixa, usada como se fosse um segredo HS256.
		JwtEncoder publicaComoSegredo = new NimbusJwtEncoder(new ImmutableSecret<>(
				new SecretKeySpec(chaveDoToken.toRSAPublicKey().getEncoded(), "HmacSHA256")));
		recusaToken(assinar(publicaComoSegredo, MacAlgorithm.HS256, TokenConfig.EMISSOR, agora, agora.plusSeconds(60)));
		recusaToken("isto-nao-e-um-token");
	}

	/** O contrato com o serviço de notificações: ele lê a chave neste endereço, e o papel com este nome. */
	@Test
	void aChavePublicadaConfereOTokenMasNaoCria() throws Exception {
		String resposta = mockMvc.perform(get("/.well-known/jwks.json")).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		RSAKey publicada = JWKSet.parse(resposta).getKeys().getFirst().toRSAKey();
		assertThat(publicada.isPrivate()).as("a parte privada não pode sair daqui").isFalse();

		Jwt token = NimbusJwtDecoder.withPublicKey(publicada.toRSAPublicKey()).build().decode(tokenDaAna());
		assertThat(token.getClaimAsString("papel")).isEqualTo("USUARIO");
		assertThat(token.getHeaders()).containsEntry("kid", publicada.getKeyID());
	}

	/** Cenário: Ana é promovida. Esperado: o próximo token diz ADMIN, mas a conta do Beto continua fechada para ela. */
	@Test
	void adminNaoAbreAContaDosOutros() throws Exception {
		jdbcTemplate.update("UPDATE usuario SET papel = 'ADMIN' WHERE id = ?", ana);
		String token = tokenDaAna();
		assertThat(new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8))
				.contains("\"papel\":\"ADMIN\"");
		mockMvc.perform(com(token, get("/usuarios/" + ana))).andExpect(status().isOk());
		mockMvc.perform(com(token, get("/usuarios/" + beto))).andExpect(status().isForbidden());
	}

	/** Cenário: Ana tenta criar dinheiro para si mesma. Esperado: 403, e o saldo continua R$ 100. */
	@Test
	void quemNaoEAdminNaoDepositaNemNaPropriaConta() throws Exception {
		mockMvc.perform(com(tokenDaAna(), deposito(ana))).andExpect(status().isForbidden());
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
	}

	/** Cenário: Ana é promovida e deposita R$ 10 para o Beto. Esperado: 200, e o log diz quem depositou. */
	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void oAdminDepositaEmQualquerConta(CapturedOutput log) throws Exception {
		jdbcTemplate.update("UPDATE usuario SET papel = 'ADMIN' WHERE id = ?", ana);
		mockMvc.perform(com(tokenDaAna(), deposito(beto))).andExpect(status().isOk());
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("110");
		assertThat(log.getAll()).contains("Depósito na conta do usuário " + beto + ", pelo administrador " + ana);
	}

	/** Cenário: Ana troca USUARIO por ADMIN dentro do próprio token. Esperado: 401, porque a assinatura não bate mais. */
	@Test
	void ninguemViraAdminMexendoNoToken() throws Exception {
		String[] partes = tokenDaAna().split("\\.");
		String conteudo = new String(Base64.getUrlDecoder().decode(partes[1]), StandardCharsets.UTF_8);
		String trocado = conteudo.replace("USUARIO", "ADMIN");
		assertThat(trocado).isNotEqualTo(conteudo);
		mockMvc.perform(com(partes[0] + "." + base64(trocado) + "." + partes[2], deposito(ana)))
				.andExpect(status().isUnauthorized());
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
	}

	/** Cenário: o cadastro pede "papel": "ADMIN". Esperado: a API ignora, e a pessoa nasce USUARIO. */
	@Test
	void ninguemSeCadastraComoAdmin() throws Exception {
		String novo = UUID.randomUUID() + "@exemplo.com";
		mockMvc.perform(post("/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
				{ "tipo": "COMUM", "nome": "Esperto", "documento": "%s", "email": "%s", "senha": "uma-senha-boa",
				  "papel": "ADMIN" }""".formatted(Documentos.cpf(), novo))).andExpect(status().isCreated());
		assertThat(jdbcTemplate.queryForObject("SELECT papel FROM usuario WHERE email = ?", String.class, novo))
				.isEqualTo("USUARIO");
	}

	/** O conteúdo do token é legível por qualquer um. Esperado: só o id, o papel e as datas, nenhum dado pessoal. */
	@Test
	void oTokenSoLevaOIdEOPapel() throws Exception {
		String conteudo = new String(Base64.getUrlDecoder().decode(tokenDaAna().split("\\.")[1]),
				StandardCharsets.UTF_8);
		assertThat(jsonMapper.readTree(conteudo).propertyNames()).containsExactlyInAnyOrder("iss", "sub", "papel", "iat",
				"exp");
	}

	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void oLogNaoMostraSenhaNemToken(CapturedOutput log) throws Exception {
		String token = tokenDaAna();
		recusado(email, "senha-errada-digitada");
		recusaToken(token + "x");
		assertThat(log.getAll()).doesNotContain(SENHA, "senha-errada-digitada", token, email);
	}

	private String tokenDaAna() throws Exception {
		// Espaços e maiúsculas no e-mail, como no cadastro: entra do mesmo jeito.
		String resposta = entrar(" " + email.toUpperCase() + " ", SENHA).andExpect(status().isOk())
				.andExpect(jsonPath("$.tipo").value("Bearer"))
				.andExpect(jsonPath("$.expiraEmSegundos").value(900))
				.andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(resposta).get("token").asString();
	}

	private String recusado(String email, String senha) throws Exception {
		return entrar(email, senha).andExpect(status().isUnauthorized())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	private ResultActions entrar(String email, String senha) throws Exception {
		return mockMvc.perform(post("/login").contentType(MediaType.APPLICATION_JSON)
				.content("{ \"email\": \"%s\", \"senha\": \"%s\" }".formatted(email, senha)));
	}

	private void aceitaToken(String token) throws Exception {
		mockMvc.perform(com(token, get("/usuarios/" + ana))).andExpect(status().isOk());
	}

	/** Tenta com as duas contas: um token ruim não pode abrir nem a do dono nem a do outro. */
	private void recusaToken(String token) throws Exception {
		mockMvc.perform(com(token, get("/usuarios/" + ana))).andExpect(status().isUnauthorized());
		mockMvc.perform(com(token, get("/usuarios/" + beto))).andExpect(status().isUnauthorized());
	}

	private String assinar(JwtEncoder encoder, String emissor, Instant criado, Instant vence) {
		return assinar(encoder, SignatureAlgorithm.RS256, emissor, criado, vence);
	}

	private String assinar(JwtEncoder encoder, JwsAlgorithm algoritmo, String emissor, Instant criado, Instant vence) {
		JwtClaimsSet conteudo = JwtClaimsSet.builder().issuer(emissor).subject("" + ana).issuedAt(criado)
				.expiresAt(vence).build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(algoritmo).build(), conteudo))
				.getTokenValue();
	}

	private static MockHttpServletRequestBuilder com(String token, MockHttpServletRequestBuilder pedido) {
		return pedido.header("Authorization", "Bearer " + token);
	}

	private static MockHttpServletRequestBuilder deposito(long usuario) {
		return post("/usuarios/" + usuario + "/depositos").contentType(MediaType.APPLICATION_JSON)
				.content("{ \"valor\": 10 }");
	}

	private static MockHttpServletRequestBuilder transferencia(long pagador, long recebedor) {
		return post("/transfer").header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
				.content("{ \"value\": 10, \"payer\": %d, \"payee\": %d }".formatted(pagador, recebedor));
	}

	private static String base64(String texto) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(texto.getBytes(StandardCharsets.UTF_8));
	}

}
