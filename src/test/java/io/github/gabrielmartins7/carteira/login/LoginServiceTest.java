package io.github.gabrielmartins7.carteira.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;

import io.github.gabrielmartins7.carteira.usuario.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Sem Spring e sem banco: só as decisões do login e do segredo. */
class LoginServiceTest {

	/**
	 * Cenário: o e-mail não existe. Esperado: o BCrypt roda mesmo assim, contra um hash qualquer. Medir o tempo
	 * daria um teste que falha às vezes; conferir que a conta foi feita prova o mesmo.
	 */
	@Test
	void emailInexistenteGastaOMesmoTempo() {
		UsuarioRepository usuarioRepository = mock(UsuarioRepository.class);
		PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
		when(passwordEncoder.encode(any())).thenReturn("hash-de-ninguem");
		when(usuarioRepository.findByEmail(any())).thenReturn(Optional.empty());
		LoginService loginService = new LoginService(usuarioRepository, passwordEncoder, mock(TokenService.class));

		assertThatThrownBy(() -> loginService.entrar(new LoginDTO("ninguem@exemplo.com", "qualquer")))
				.isInstanceOf(BadCredentialsException.class);
		verify(passwordEncoder).matches(eq("qualquer"), eq("hash-de-ninguem"));
	}

	/** Cenário: alguém configura um segredo de 5 letras. Esperado: a API se recusa a subir. */
	@Test
	void segredoCurtoNaoEAceito() {
		var propriedades = new TokenProperties("Y3VydG8=", Duration.ofMinutes(30)); // "curto" em Base64
		assertThatThrownBy(() -> new TokenConfig().segredoDoToken(propriedades))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("32 bytes");
	}

	/** Cenário: nenhum segredo configurado. Esperado: um sorteado de 32 bytes, diferente a cada subida. */
	@Test
	void semSegredoSorteiaUm() {
		var propriedades = new TokenProperties("", Duration.ofMinutes(30));
		byte[] primeiro = new TokenConfig().segredoDoToken(propriedades).getEncoded();
		byte[] segundo = new TokenConfig().segredoDoToken(propriedades).getEncoded();
		assertThat(primeiro).hasSize(32).isNotEqualTo(segundo);
	}

	@Test
	void osToStringNaoMostramSegredos() {
		assertThat(new LoginDTO("ana@exemplo.com", "segredo123").toString()).doesNotContain("ana@", "segredo123");
		assertThat(new TokenDTO("eyJabc", "Bearer", 1).toString()).doesNotContain("eyJabc");
		assertThat(new TokenProperties("chave-secreta", Duration.ZERO).toString()).doesNotContain("chave-secreta");
	}

}
