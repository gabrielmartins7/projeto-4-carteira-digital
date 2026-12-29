package io.github.gabrielmartins7.carteira.login;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import io.github.gabrielmartins7.carteira.usuario.UsuarioDomain;
import io.github.gabrielmartins7.carteira.usuario.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mantém a pessoa logada sem guardar a senha no celular, e permite sair de verdade.
 *
 * <p>O token de renovação tem duas partes: {@code <id da sessão>.<segredo>}. O id acha a linha, e o segredo prova que
 * quem pede é o aparelho certo. No banco fica só o hash do segredo.
 *
 * <p><b>Cada token só renova uma vez.</b> A resposta traz outro, e o velho morre. É assim que se descobre um roubo:
 * <pre>
 * 10:00  o ladrão copia o token A do celular da Ana
 * 10:15  Ana renova com A e recebe B
 * 10:20  o ladrão tenta A: já foi usado. Alguém tem uma cópia, e não sabemos quem é quem
 *        a sessão inteira é encerrada, e quem souber a senha entra de novo
 * </pre>
 */
@Service
public class SessaoService {

	private static final Logger LOG = LoggerFactory.getLogger(SessaoService.class);

	/** SecureRandom, e não Random: a sequência do Random pode ser descoberta a partir de alguns valores. */
	private static final SecureRandom SORTEIO = new SecureRandom();

	private final SessaoRepository sessaoRepository;

	private final UsuarioRepository usuarioRepository;

	private final TokenService tokenService;

	private final SessaoProperties sessaoProperties;

	private final Clock clock;

	SessaoService(SessaoRepository sessaoRepository, UsuarioRepository usuarioRepository, TokenService tokenService,
			SessaoProperties sessaoProperties, Clock clock) {
		this.sessaoRepository = sessaoRepository;
		this.usuarioRepository = usuarioRepository;
		this.tokenService = tokenService;
		this.sessaoProperties = sessaoProperties;
		this.clock = clock;
	}

	/** Chamado depois que a senha confere. Cada login abre uma sessão nova: celular e tablet não se atrapalham. */
	@Transactional
	public TokenDTO abrir(UsuarioDomain usuario) {
		String segredo = sortear();
		SessaoDomain sessao = sessaoRepository
				.save(new SessaoDomain(usuario.getId(), hash(segredo), clock.instant(), sessaoProperties.validade()));
		return tokenService.criar(usuario, sessao.getId() + "." + segredo);
	}

	/**
	 * Troca um token de renovação por um par novo.
	 *
	 * <p><b>A tolerância.</b> No celular, a resposta pode se perder: a API trocou A por B, mas o aplicativo só conhece A
	 * e tenta de novo. Sem tolerância, isso pareceria roubo, e um túnel do metrô derrubaria a sessão. Por isso, o token
	 * anterior ainda serve por 30 segundos.
	 *
	 * <p>{@code noRollbackFor}: uma exceção desfaz a transação, e com ela iria embora o encerramento da sessão roubada.
	 * Aqui queremos os dois: responder 401 E gravar que a sessão acabou.
	 */
	@Transactional(noRollbackFor = SessaoInvalidaException.class)
	public TokenDTO renovar(String token) {
		Partes partes = ler(token);
		Instant agora = clock.instant();
		SessaoDomain sessao = sessaoRepository.trancar(partes.sessaoId()).filter(achada -> achada.aberta(agora))
				.orElseThrow(SessaoInvalidaException::new);

		String segredo = sortear();
		if (confere(partes.segredo(), sessao.getTokenHash())) {
			sessao.renovar(hash(segredo), agora, sessaoProperties.validade());
		}
		else if (confere(partes.segredo(), sessao.getTokenAnteriorHash())
				&& agora.isBefore(sessao.getRenovadaEm().plus(sessaoProperties.tolerancia()))) {
			sessao.repetirRenovacao(hash(segredo));
		}
		else {
			sessao.encerrar(agora);
			LOG.warn("Token de renovação já usado: sessão do usuário {} encerrada", sessao.getUsuarioId());
			throw new SessaoInvalidaException();
		}

		// Lê o usuário de novo: se o papel dele mudou, o token novo já sai com o papel certo.
		UsuarioDomain usuario = usuarioRepository.findById(sessao.getUsuarioId())
				.orElseThrow(SessaoInvalidaException::new);
		return tokenService.criar(usuario, sessao.getId() + "." + segredo);
	}

	/** Sai deste aparelho. Token que não vale não é erro: a pessoa queria sair, e já está fora. */
	@Transactional
	public void encerrar(String token) {
		Partes partes;
		try {
			partes = ler(token);
		}
		catch (SessaoInvalidaException malEscrito) {
			return;
		}
		sessaoRepository.trancar(partes.sessaoId())
				.filter(sessao -> confere(partes.segredo(), sessao.getTokenHash())
						|| confere(partes.segredo(), sessao.getTokenAnteriorHash()))
				.ifPresent(sessao -> sessao.encerrar(clock.instant()));
	}

	/** Sai de todos os aparelhos. Exemplo: a pessoa perdeu o celular e entra pelo computador para fazer isto. */
	@Transactional
	public void encerrarTodas(Long usuarioId) {
		sessaoRepository.encerrarTodas(usuarioId, clock.instant());
	}

	@Transactional
	public int apagarAntigas() {
		return sessaoRepository.apagarAntigas(clock.instant());
	}

	private record Partes(UUID sessaoId, String segredo) {
	}

	private static Partes ler(String token) {
		int ponto = token.indexOf('.');
		try {
			return new Partes(UUID.fromString(token.substring(0, Math.max(ponto, 0))), token.substring(ponto + 1));
		}
		catch (IllegalArgumentException naoEUuid) {
			throw new SessaoInvalidaException();
		}
	}

	/** 32 bytes = 256 bits sorteados. Base64 "de URL" não usa + nem /, que dariam problema em alguns lugares. */
	private static String sortear() {
		byte[] bytes = new byte[32];
		SORTEIO.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/**
	 * SHA-256, que é rápido, e não o BCrypt da senha. O BCrypt é lento de propósito porque senhas são fáceis de
	 * adivinhar ("ana123"). Um valor sorteado de 256 bits não se adivinha, então a lentidão não protegeria nada.
	 */
	private static String hash(String segredo) {
		return HashUtils.sha256(segredo);
	}

	private static boolean confere(String segredo, String hash) {
		return hash != null && hash(segredo).equals(hash);
	}

}
