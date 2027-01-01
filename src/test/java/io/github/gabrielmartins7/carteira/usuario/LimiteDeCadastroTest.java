package io.github.gabrielmartins7.carteira.usuario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.Callable;

import io.github.gabrielmartins7.carteira.AoMesmoTempo;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** O limite de cadastros por endereço de internet. Cada teste usa um endereço, para um não gastar o limite do outro. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "carteira.tentativas.cadastros-por-endereco=10") // o valor de verdade
@AutoConfigureMockMvc
class LimiteDeCadastroTest {

	@Autowired
	private MockMvc mockMvc;

	/** Cenário: 10 cadastros do mesmo lugar. Esperado: o 11º dá 429 e diz quanto esperar; de outro lugar, continua dando. */
	@Test
	void oDecimoPrimeiroEBarrado() throws Exception {
		for (int i = 0; i < 10; i++) {
			cadastrar("10.0.0.1", email()).andExpect(status().isCreated());
		}
		cadastrar("10.0.0.1", email()).andExpect(status().isTooManyRequests())
				.andExpect(header().exists("Retry-After"))
				.andExpect(jsonPath("$.detail").value("Muitas tentativas. Tente de novo em 15 minutos"));
		cadastrar("10.0.0.2", email()).andExpect(status().isCreated());
	}

	/** Cenário: testar uma lista de e-mails para achar clientes. Esperado: o "já cadastrado" também gasta o limite. */
	@Test
	void oCadastroRecusadoTambemConta() throws Exception {
		String email = email();
		cadastrar("10.0.0.3", email).andExpect(status().isCreated());
		for (int i = 0; i < 9; i++) {
			cadastrar("10.0.0.3", email).andExpect(status().isConflict());
		}
		cadastrar("10.0.0.3", email).andExpect(status().isTooManyRequests());
	}

	/**
	 * Cenário: uma faculdade inteira sai pelo mesmo endereço, e 11 pessoas erraram a senha. Esperado: um aluno novo ainda
	 * consegue se cadastrar. Se as duas contagens fossem uma só, ele levaria 429.
	 */
	@Test
	void oLoginTemOutraContagem() throws Exception {
		for (int i = 0; i < 11; i++) {
			mockMvc.perform(post("/login").contentType(MediaType.APPLICATION_JSON)
					.content("{ \"email\": \"%s\", \"senha\": \"errada\" }".formatted(email())).with(pedido -> {
						pedido.setRemoteAddr("10.0.0.4");
						return pedido;
					})).andExpect(status().isUnauthorized());
		}
		cadastrar("10.0.0.4", email()).andExpect(status().isCreated());
	}

	/** Cenário: 30 cadastros ao mesmo tempo. Esperado: exatamente 10 passam. */
	@Test
	void pedidosJuntosNaoFuramOLimite() throws Exception {
		Callable<Boolean> pedido = () -> cadastrar("10.0.0.5", email()).andReturn().getResponse().getStatus() == 201;
		assertThat(AoMesmoTempo.contarAceitas(Collections.nCopies(30, pedido))).isEqualTo(10);
	}

	private ResultActions cadastrar(String endereco, String email) throws Exception {
		return mockMvc.perform(post("/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
				{ "tipo": "COMUM", "nome": "Ana", "documento": "%s", "email": "%s", "senha": "uma-senha-boa" }"""
				.formatted(Documentos.cpf(), email)).with(pedido -> {
					pedido.setRemoteAddr(endereco);
					return pedido;
				}));
	}

	private static String email() {
		return UUID.randomUUID() + "@exemplo.com";
	}

}
