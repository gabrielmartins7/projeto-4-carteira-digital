package io.github.gabrielmartins7.carteira.login;

import java.util.UUID;

import io.github.gabrielmartins7.carteira.usuario.UsuarioDomain;
import io.github.gabrielmartins7.carteira.usuario.UsuarioRepository;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Confere e-mail e senha. Quem cria o token é o {@link TokenService}. */
@Service
public class LoginService {

	private final UsuarioRepository usuarioRepository;

	private final PasswordEncoder passwordEncoder;

	private final TokenService tokenService;

	/** O hash de uma senha que ninguém conhece, para comparar quando o e-mail não existe. */
	private final String hashDeNinguem;

	LoginService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder, TokenService tokenService) {
		this.usuarioRepository = usuarioRepository;
		this.passwordEncoder = passwordEncoder;
		this.tokenService = tokenService;
		this.hashDeNinguem = passwordEncoder.encode(UUID.randomUUID().toString());
	}

	/**
	 * Troca e-mail e senha por um token.
	 *
	 * <p><b>Quem erra não descobre o que errou.</b> E-mail inexistente e senha errada dão a mesma mensagem. Senão,
	 * bastaria testar uma lista de e-mails para saber quem é cliente.
	 *
	 * <p>O TEMPO também conta. O BCrypt leva dezenas de milissegundos; se só rodasse quando o e-mail existe, a
	 * resposta rápida denunciaria os que não existem:
	 * <pre>
	 * sem o hashDeNinguem   e-mail existe: ~80 ms    não existe: ~3 ms   dá para distinguir
	 * com o hashDeNinguem   e-mail existe: ~80 ms    não existe: ~80 ms
	 * </pre>
	 */
	public TokenDTO entrar(LoginDTO login) {
		UsuarioDomain usuario = usuarioRepository.findByEmail(login.email()).orElse(null);
		String hash = usuario == null ? hashDeNinguem : usuario.getSenhaHash();
		// matches() refaz o hash com o mesmo sal e compara. Não existe "descriptografar" a senha.
		boolean senhaConfere = passwordEncoder.matches(login.senha(), hash);
		if (usuario == null || !senhaConfere) {
			throw new BadCredentialsException("E-mail ou senha incorretos");
		}
		return tokenService.criar(usuario.getId());
	}

}
