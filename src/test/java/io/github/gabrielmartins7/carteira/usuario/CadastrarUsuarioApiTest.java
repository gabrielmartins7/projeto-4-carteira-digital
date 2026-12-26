package io.github.gabrielmartins7.carteira.usuario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.gabrielmartins7.carteira.Logado;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Do JSON até o PostgreSQL de verdade. Cada teste usa documento e e-mail próprios, então a ordem não importa. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class CadastrarUsuarioApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	/** Cenário: cadastra Ana. Esperado: 201, CPF escondido, nenhuma senha na resposta e conta com saldo zero. */
	@Test
	void cadastraEAbreAConta() throws Exception {
		String email = email();
		String location = cadastrar("COMUM", "529.982.247-25", "  " + email.toUpperCase() + " ", "uma-senha-boa")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.nome").value("Ana"))
				.andExpect(jsonPath("$.documento").value("***.982.247-**"))
				.andExpect(jsonPath("$.email").value(email)) // sem espaços e em minúsculas
				.andExpect(content().string(not(containsString("senha"))))
				.andReturn().getResponse().getHeader("Location");

		long id = Long.parseLong(location.substring("/usuarios/".length()));
		mockMvc.perform(get(location).with(Logado.como(id))).andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
		mockMvc.perform(get(location + "/conta").with(Logado.como(id)))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("\"saldo\":0.00")));
	}

	/** Cenário: lojista com o CNPJ novo, de letras. Esperado: 201. */
	@Test
	void cadastraLojistaComCnpjDeLetras() throws Exception {
		cadastrar("LOJISTA", "12.abc.345/01de-35", email(), "uma-senha-boa")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.documento").value("12.ABC.345/01DE-35"));
	}

	/** Cenário: olha a senha direto na tabela. Esperado: um hash que confere, e diferente a cada cadastro. */
	@Test
	void guardaSoOHashDaSenha() throws Exception {
		String ana = email();
		String beto = email();
		cadastrar("COMUM", Documentos.cpf(), ana, "mesma-senha").andExpect(status().isCreated());
		cadastrar("COMUM", Documentos.cpf(), beto, "mesma-senha").andExpect(status().isCreated());

		String hashDaAna = hash(ana);
		assertThat(hashDaAna).startsWith("{bcrypt}").doesNotContain("mesma-senha");
		assertThat(passwordEncoder.matches("mesma-senha", hashDaAna)).isTrue();
		assertThat(passwordEncoder.matches("outra-senha", hashDaAna)).isFalse();
		assertThat(hashDaAna).isNotEqualTo(hash(beto)); // o sal
	}

	/** Cenário: tudo errado de uma vez. Esperado: 400 com todos os campos, para corrigir numa tentativa só. */
	@Test
	void mostraTodosOsErrosDeUmaVez() throws Exception {
		mockMvc.perform(post("/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
				{ "tipo": "COMUM", "nome": " ", "documento": "111.111.111-11", "email": "sem-arroba", "senha": "123" }"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erros.nome").value("informe o nome"))
				.andExpect(jsonPath("$.erros.documento").value("CPF inválido"))
				.andExpect(jsonPath("$.erros.email").value("e-mail inválido"))
				.andExpect(jsonPath("$.erros.senha").value("use pelo menos 8 caracteres"));
	}

	@Test
	void corpoVazioPedeTodosOsCampos() throws Exception {
		mockMvc.perform(post("/usuarios").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erros.length()").value(5));
	}

	/** Cenário: o documento de um tipo no outro. Esperado: 400 nos dois. */
	@Test
	void oDocumentoTemQueSerDoTipoCerto() throws Exception {
		cadastrar("LOJISTA", Documentos.cpf(), email(), "uma-senha-boa")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.erros.documento").value("CNPJ inválido"));
		cadastrar("COMUM", Documentos.cnpj(), email(), "uma-senha-boa")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.erros.documento").value("CPF inválido"));
	}

	@Test
	void tipoQueNaoExiste() throws Exception {
		cadastrar("ADMIN", Documentos.cpf(), email(), "uma-senha-boa")
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.erros.tipo").value("valor inválido"));
	}

	/** Cenário: 40 letras "ã" são 80 bytes, mais que os 72 do BCrypt. Esperado: 400 com explicação, e não 500. */
	@Test
	void senhaMaiorQueOBcryptAguenta() throws Exception {
		cadastrar("COMUM", Documentos.cpf(), email(), "ã".repeat(40))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erros.senha").value("senha longa demais: use até 72 letras sem acento"));
	}

	@Test
	void documentoEEmailNaoSeRepetem() throws Exception {
		String cpf = Documentos.cpf();
		String email = email();
		cadastrar("COMUM", cpf, email, "uma-senha-boa").andExpect(status().isCreated());

		cadastrar("COMUM", cpf, email(), "uma-senha-boa")
				.andExpect(status().isConflict()).andExpect(jsonPath("$.erros.documento").value("já cadastrado"));
		cadastrar("COMUM", Documentos.cpf(), email.toUpperCase(), "uma-senha-boa")
				.andExpect(status().isConflict()).andExpect(jsonPath("$.erros.email").value("já cadastrado"));
	}

	/**
	 * Cenário: 10 cadastros iguais ao mesmo tempo. Esperado: exatamente um 201 e nove 409.
	 *
	 * <p>Se o código perguntasse "já existe?" antes do INSERT, vários receberiam "não" juntos.
	 */
	@Test
	void dezCadastrosIguaisAoMesmoTempo() throws Exception {
		String cpf = Documentos.cpf();
		String email = email();
		Callable<Integer> cadastro = () -> cadastrar("COMUM", cpf, email, "uma-senha-boa")
				.andReturn().getResponse().getStatus();

		List<Integer> respostas = new ArrayList<>();
		// Uma thread virtual por tarefa. invokeAll dispara todas e espera a última; o try fecha tudo no fim.
		try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
			for (Future<Integer> resposta : executor.invokeAll(Collections.nCopies(10, cadastro))) {
				respostas.add(resposta.get());
			}
		}

		assertThat(respostas).filteredOn(codigo -> codigo == 201).hasSize(1);
		assertThat(respostas).filteredOn(codigo -> codigo == 409).hasSize(9);
	}

	/** Cenário: um token válido de um usuário que não existe mais. */
	@Test
	void usuarioQueNaoExiste() throws Exception {
		mockMvc.perform(get("/usuarios/999999").with(Logado.como(999999))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.detail").value("Nenhum usuário com o id 999999"));
		mockMvc.perform(get("/usuarios/999999/conta").with(Logado.como(999999))).andExpect(status().isNotFound());
		mockMvc.perform(get("/usuarios/abc").with(Logado.como(1))).andExpect(status().isForbidden());
	}

	/** Cenário: um UPDATE direto no banco, como faria um bug ou um script. Esperado: o banco recusa. */
	@Test
	void oBancoRecusaSaldoNegativo() throws Exception {
		String email = email();
		cadastrar("COMUM", Documentos.cpf(), email, "uma-senha-boa").andExpect(status().isCreated());

		assertThatThrownBy(() -> jdbcTemplate.update("""
				UPDATE conta SET saldo = -0.01 WHERE usuario_id = (SELECT id FROM usuario WHERE email = ?)""", email))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("ck_conta_saldo");
	}

	/** Se alguém escrever o cadastro no log, a senha e o CPF não podem aparecer. */
	@Test
	void oToStringNaoMostraDadosPessoais() {
		var cadastro = new CadastroDeUsuarioDTO(TipoUsuarioEnum.COMUM, "Ana", "52998224725", "ana@exemplo.com", "segredo123");
		assertThat(cadastro.toString()).doesNotContain("segredo123", "52998224725", "ana@exemplo.com");
	}

	/**
	 * Cenário: cadastro repetido, e olhamos tudo o que foi para o log. Esperado: nem o CPF nem o e-mail.
	 *
	 * <p>O PostgreSQL explica a recusa com "Key (documento)=(52998224725) already exists", e o Hibernate
	 * escreve isso no log. O {@code logServerErrorDetail=false} do application.properties corta esse detalhe.
	 */
	@Test
	@ExtendWith(OutputCaptureExtension.class) // guarda o que sai no console durante o teste
	void oLogNaoMostraDadosPessoais(CapturedOutput log) throws Exception {
		String cpf = Documentos.cpf();
		String email = email();
		cadastrar("COMUM", cpf, email, "uma-senha-boa").andExpect(status().isCreated());
		cadastrar("COMUM", cpf, email(), "uma-senha-boa").andExpect(status().isConflict());
		cadastrar("COMUM", Documentos.cpf(), email, "uma-senha-boa").andExpect(status().isConflict());

		assertThat(log.getAll()).contains("uk_usuario_documento", "uk_usuario_email") // o motivo continua lá
				.doesNotContain(cpf, email);
	}

	private ResultActions cadastrar(String tipo, String documento, String email, String senha) throws Exception {
		return mockMvc.perform(post("/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
				{ "tipo": "%s", "nome": "Ana", "documento": "%s", "email": "%s", "senha": "%s" }"""
				.formatted(tipo, documento, email, senha)));
	}

	private static String email() {
		return UUID.randomUUID() + "@exemplo.com";
	}

	private String hash(String email) {
		return jdbcTemplate.queryForObject("SELECT senha_hash FROM usuario WHERE email = ?", String.class, email);
	}

}
