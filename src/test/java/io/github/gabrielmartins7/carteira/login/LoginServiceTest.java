package io.github.gabrielmartins7.carteira.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import com.nimbusds.jose.jwk.RSAKey;
import io.github.gabrielmartins7.carteira.usuario.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Sem Spring e sem banco: só as decisões do login e da chave. */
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
		LoginService loginService = new LoginService(usuarioRepository, passwordEncoder, mock(SessaoService.class),
				mock(TentativaService.class));

		assertThatThrownBy(() -> loginService.entrar(new LoginDTO("ninguem@exemplo.com", "qualquer"), "127.0.0.1"))
				.isInstanceOf(BadCredentialsException.class);
		verify(passwordEncoder).matches(eq("qualquer"), eq("hash-de-ninguem"));
	}

	/** Cenário: a chave configurada é boa. Esperado: é ela que assina, e o nome dela não muda ao reiniciar. */
	@Test
	void usaAChaveConfigurada() throws Exception {
		String base64 = chaveRsa(2048);
		assertThat(chave(base64).toRSAPrivateKey().getEncoded()).isEqualTo(Base64.getDecoder().decode(base64));
		assertThat(chave(base64).getKeyID()).isNotBlank().isEqualTo(chave(base64).getKeyID());
	}

	/** Cenário: chave fraca e textos que não são chave. Esperado: a API se recusa a subir, sem mostrar o valor. */
	@Test
	void chaveRuimNaoEAceita() throws Exception {
		for (String ruim : List.of(chaveRsa(1024), "Y3VydG8=", "isto nao e base64")) {
			assertThatThrownBy(() -> chave(ruim)).isInstanceOf(IllegalStateException.class).hasNoCause()
					.hasMessageContaining("carteira.token.chave-privada").hasMessageNotContaining(ruim);
		}
	}

	/** Cenário: nenhuma chave configurada. Esperado: uma sorteada, diferente a cada subida. */
	@Test
	void semChaveSorteiaUma() {
		assertThat(chave("").size()).isEqualTo(2048);
		assertThat(chave("").getKeyID()).isNotEqualTo(chave("").getKeyID());
	}

	@Test
	void osToStringNaoMostramSegredos() {
		assertThat(new LoginDTO("ana@exemplo.com", "segredo123").toString()).doesNotContain("ana@", "segredo123");
		assertThat(new TokenDTO("eyJabc", "Bearer", 1, "renova-abc").toString()).doesNotContain("eyJabc", "renova-abc");
		assertThat(new TokenDeRenovacaoDTO("renova-abc").toString()).doesNotContain("renova-abc");
		assertThat(new TokenProperties("chave-secreta", Duration.ZERO).toString()).doesNotContain("chave-secreta");
	}

	private static RSAKey chave(String base64) {
		return new TokenConfig().chaveDoToken(new TokenProperties(base64, Duration.ofMinutes(30)));
	}

	private static String chaveRsa(int bits) throws Exception {
		KeyPairGenerator gerador = KeyPairGenerator.getInstance("RSA");
		gerador.initialize(bits);
		return Base64.getEncoder().encodeToString(gerador.generateKeyPair().getPrivate().getEncoded());
	}

}
