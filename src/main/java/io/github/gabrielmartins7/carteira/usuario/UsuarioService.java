package io.github.gabrielmartins7.carteira.usuario;

import java.time.Clock;

import io.github.gabrielmartins7.carteira.conta.ContaService;
import io.github.gabrielmartins7.carteira.erro.JaCadastradoException;
import io.github.gabrielmartins7.carteira.erro.NaoEncontradoException;
import org.hibernate.exception.ConstraintViolationException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Regras dos usuários. O controller cuida do HTTP; daqui para dentro ninguém sabe que existe HTTP. */
@Service
public class UsuarioService {

	private final UsuarioRepository usuarioRepository;

	private final ContaService contaService;

	private final PasswordEncoder passwordEncoder;

	private final TransactionTemplate transactionTemplate;

	private final Clock clock;

	UsuarioService(UsuarioRepository usuarioRepository, ContaService contaService, PasswordEncoder passwordEncoder,
			TransactionTemplate transactionTemplate, Clock clock) {
		this.usuarioRepository = usuarioRepository;
		this.contaService = contaService;
		this.passwordEncoder = passwordEncoder;
		this.transactionTemplate = transactionTemplate;
		this.clock = clock;
	}

	/**
	 * Cadastra o usuário e abre a conta dele, com saldo zero.
	 *
	 * <p><b>Por que não tem {@code @Transactional}?</b> Porque ele abriria a transação na primeira linha, e o
	 * hash da senha é lento. Durante esse tempo, uma das 10 conexões do banco ficaria presa sem fazer nada.
	 * Com o {@link TransactionTemplate}, escolhemos o trecho exato:
	 * <pre>
	 * hash da senha ........ sem conexão
	 * INSERT usuario ....... com conexão ┐ uma transação: ou os dois, ou nenhum
	 * INSERT conta ......... com conexão ┘
	 * </pre>
	 * Regra que vale para o projeto todo: <b>transação curta, só com banco dentro</b>.
	 */
	public UsuarioDetalheDTO cadastrar(CadastroDeUsuarioDTO cadastro) {
		String senhaHash = passwordEncoder.encode(cadastro.senha());
		try {
			return transactionTemplate.execute(transacao -> {
				UsuarioDomain usuario = usuarioRepository.save(new UsuarioDomain(cadastro, senhaHash, clock.instant()));
				contaService.abrir(usuario.getId());
				return UsuarioDetalheDTO.de(usuario);
			});
		}
		catch (DataIntegrityViolationException erro) {
			// Não perguntamos antes se o e-mail existe: entre a pergunta e o INSERT, outro cadastro poderia
			// entrar. Quem decide, sem brecha, é o UNIQUE do banco. Aqui só traduzimos a recusa.
			// O catch fica FORA da transação: no PostgreSQL, depois de um erro ela não aceita mais nada.
			if (violou(erro, "uk_usuario_documento")) {
				throw new JaCadastradoException("documento");
			}
			if (violou(erro, "uk_usuario_email")) {
				throw new JaCadastradoException("email");
			}
			throw erro; // qualquer outra restrição é defeito nosso: melhor o 500 do que uma mensagem errada
		}
	}

	@Transactional(readOnly = true)
	public UsuarioDetalheDTO buscar(Long id) {
		return usuarioRepository.findById(id).map(UsuarioDetalheDTO::de)
				.orElseThrow(() -> new NaoEncontradoException("Nenhum usuário com o id " + id));
	}

	private static boolean violou(DataIntegrityViolationException erro, String restricao) {
		return erro.getCause() instanceof ConstraintViolationException causa
				&& restricao.equals(causa.getConstraintName());
	}

}
