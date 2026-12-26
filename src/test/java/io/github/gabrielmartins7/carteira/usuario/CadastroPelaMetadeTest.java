package io.github.gabrielmartins7.carteira.usuario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.conta.ContaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Prova o "ou os dois, ou nenhum": se a conta falhar, o usuário também não fica. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class CadastroPelaMetadeTest {

	@Autowired
	private UsuarioService usuarioService;

	@Autowired
	private UsuarioRepository usuarioRepository;

	/** Troca o service de verdade por um falso, que podemos mandar falhar. */
	@MockitoBean
	private ContaService contaService;

	/** Cenário: o INSERT do usuário já foi, e abrir a conta falha. Esperado: o usuário é desfeito. */
	@Test
	void seAContaFalharOUsuarioNaoFica() {
		doThrow(new IllegalStateException("falha simulada")).when(contaService).abrir(any());

		var cadastro = new CadastroDeUsuarioDTO(TipoUsuarioEnum.COMUM, "Ana", Documentos.cpf(), "ana@exemplo.com", "uma-senha-boa");
		assertThatThrownBy(() -> usuarioService.cadastrar(cadastro)).hasMessage("falha simulada");

		assertThat(usuarioRepository.count()).isZero();
	}

}
