package io.github.gabrielmartins7.carteira.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadLocalRandom;

import io.github.gabrielmartins7.carteira.AoMesmoTempo;
import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** O limite de tentativas de login. Cada teste usa um endereço sorteado, para um não gastar o limite do outro. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
@AutoConfigureMockMvc
class TentativaApiTest {

	private static final String SENHA = "uma-senha-boa";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private TentativaService tentativaService;

	@Autowired
	private ContasDeTeste contasDeTeste;

	private String email;

	private String endereco;

	@BeforeEach
	void criarAna() {
		email = UUID.randomUUID() + "@exemplo.com";
		endereco = enderecoNovo();
		jdbcTemplate.update("UPDATE usuario SET email = ?, senha_hash = ? WHERE id = ?", email,
				passwordEncoder.encode(SENHA), contasDeTeste.comum("0"));
	}

	/** Cenário: cinco erros. Esperado: a sexta é barrada, mesmo com a senha certa, e diz quanto esperar. */
	@Test
	void naSextaTentativaBarraAteASenhaCerta() throws Exception {
		errar(email, 5);
		barrado(entrar(email, SENHA)).andExpect(jsonPath("$.detail").value("Muitas tentativas. Tente de novo em 15 minutos"));
	}

	/** Cenário: o e-mail não existe. Esperado: barrado igual, senão o 429 contaria quem é cliente. */
	@Test
	void emailQueNaoExisteTambemEBarrado() throws Exception {
		String ninguem = UUID.randomUUID() + "@exemplo.com";
		errar(ninguem, 5);
		barrado(entrar(ninguem, SENHA));
	}

	/** Cenário: um estranho erra a senha da Ana. Esperado: ele fica barrado, e ela entra do celular dela. */
	@Test
	void quemErraNaoTrancaADona() throws Exception {
		errar(email, 5);
		barrado(entrar(email, SENHA));
		endereco = enderecoNovo();
		entrar(email, SENHA).andExpect(status().isOk());
	}

	@Test
	void acertarZeraAContagem() throws Exception {
		errar(email, 4);
		entrar(email, SENHA).andExpect(status().isOk());
		errar(email, 5);
	}

	/** Cenário: a janela de 15 minutos acabou. Esperado: a contagem recomeça do zero. */
	@Test
	void depoisDaJanelaPodeTentarDeNovo() throws Exception {
		errar(email, 5);
		barrado(entrar(email, SENHA));
		vencerContagens();
		entrar(email, SENHA).andExpect(status().isOk());
	}

	/** Cenário: a mesma senha testada em 100 e-mails. Esperado: o endereço é barrado, e acertar um não zera a conta dele. */
	@Test
	void umaSenhaEmMuitosEmailsTambemEBarrada() throws Exception {
		jdbcTemplate.update("INSERT INTO tentativa_de_login VALUES (?, 99, now() + interval '15 minutes')",
				HashUtils.sha256(endereco));
		entrar(email, SENHA).andExpect(status().isOk()); // a 100ª, que acertou, é descontada
		errar(UUID.randomUUID() + "@exemplo.com", 1);
		barrado(entrar(UUID.randomUUID() + "@exemplo.com", SENHA));
	}

	/** Cenário: 50 senhas ao mesmo tempo. Esperado: só 5 são conferidas. Contar depois de conferir deixaria passar todas. */
	@Test
	void pedidosJuntosNaoFuramOLimite() throws Exception {
		Callable<Boolean> pedido = () -> entrar(email, "errada").andReturn().getResponse().getStatus() == 401;
		assertThat(AoMesmoTempo.contarAceitas(Collections.nCopies(50, pedido))).isEqualTo(5);
	}

	@Test
	void aLimpezaApagaSoAsVencidas() throws Exception {
		errar(email, 1);
		tentativaService.apagarVencidas();
		assertThat(contagens()).isEqualTo(1);
		vencerContagens();
		tentativaService.apagarVencidas();
		assertThat(contagens()).isZero();
	}

	private int contagens() {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM tentativa_de_login WHERE chave = ?", Integer.class,
				HashUtils.sha256(endereco));
	}

	private void vencerContagens() {
		jdbcTemplate.update("UPDATE tentativa_de_login SET vence_em = now() - interval '1 second' WHERE chave IN (?, ?)",
				HashUtils.sha256(endereco), HashUtils.sha256(email + "|" + endereco));
	}

	private void errar(String email, int vezes) throws Exception {
		for (int i = 0; i < vezes; i++) {
			entrar(email, "senha-errada").andExpect(status().isUnauthorized());
		}
	}

	private static ResultActions barrado(ResultActions resposta) throws Exception {
		return resposta.andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
	}

	private ResultActions entrar(String email, String senha) throws Exception {
		return mockMvc.perform(post("/login").contentType(MediaType.APPLICATION_JSON)
				.content("{ \"email\": \"%s\", \"senha\": \"%s\" }".formatted(email, senha)).with(pedido -> {
					pedido.setRemoteAddr(endereco);
					return pedido;
				}));
	}

	private static String enderecoNovo() {
		ThreadLocalRandom sorteio = ThreadLocalRandom.current();
		return "10.%d.%d.%d".formatted(sorteio.nextInt(256), sorteio.nextInt(256), sorteio.nextInt(256));
	}

}
