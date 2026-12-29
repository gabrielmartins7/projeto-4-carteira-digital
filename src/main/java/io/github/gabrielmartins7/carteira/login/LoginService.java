package io.github.gabrielmartins7.carteira.login;

import java.util.UUID;

import io.github.gabrielmartins7.carteira.usuario.UsuarioDomain;
import io.github.gabrielmartins7.carteira.usuario.UsuarioRepository;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Confere e-mail e senha. Quem abre a sessão e entrega os tokens é o {@link SessaoService}. */
@Service
public class LoginService {

	private final UsuarioRepository usuarioRepository;

	private final PasswordEncoder passwordEncoder;

	private final SessaoService sessaoService;

	private final TentativaService tentativaService;

	/** O hash de uma senha que ninguém conhece, para comparar quando o e-mail não existe. */
	private final String hashDeNinguem;

	LoginService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder, SessaoService sessaoService,
			TentativaService tentativaService) {
		this.usuarioRepository = usuarioRepository;
		this.passwordEncoder = passwordEncoder;
		this.sessaoService = sessaoService;
		this.tentativaService = tentativaService;
		this.hashDeNinguem = passwordEncoder.encode(UUID.randomUUID().toString());
	}

	/**
	 * Troca e-mail e senha pelos tokens.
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
	 *
	 * @param endereco de onde veio o pedido, para limitar as tentativas
	 */
	public TokenDTO entrar(LoginDTO login, String endereco) {
		// Antes do BCrypt: quem já passou do limite não gasta nem o nosso processador.
		tentativaService.registrar(login.email(), endereco);
		UsuarioDomain usuario = usuarioRepository.findByEmail(login.email()).orElse(null);
		String hash = usuario == null ? hashDeNinguem : usuario.getSenhaHash();
		// matches() refaz o hash com o mesmo sal e compara. Não existe "descriptografar" a senha.
		boolean senhaConfere = passwordEncoder.matches(login.senha(), hash);
		if (usuario == null || !senhaConfere) {
			throw new BadCredentialsException("E-mail ou senha incorretos");
		}
		tentativaService.acertou(login.email(), endereco);
		return sessaoService.abrir(usuario);
	}

}
