package io.github.gabrielmartins7.carteira.erro;

import java.util.Map;
import java.util.TreeMap;

import io.github.gabrielmartins7.carteira.autorizador.AutorizadorForaException;
import io.github.gabrielmartins7.carteira.login.MuitasTentativasException;
import io.github.gabrielmartins7.carteira.login.SessaoInvalidaException;
import tools.jackson.databind.DatabindException;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Transforma exceções em respostas de erro, num lugar só. Formato Problem Details (RFC 9457):
 * <pre>
 * { "title": "Bad Request", "status": 400, "detail": "Dados inválidos",
 *   "erros": { "documento": "CPF inválido", "senha": "use pelo menos 8 caracteres" } }
 * </pre>
 *
 * <p>{@code @Order}: o Spring tem um tratador próprio para os erros dele. Este vem antes, senão as respostas
 * de validação sairiam sem o mapa {@code erros}.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class ErroHandler {

	/** O {@code @Valid} reprovou algum campo. */
	@ExceptionHandler(MethodArgumentNotValidException.class)
	ProblemDetail dadosInvalidos(MethodArgumentNotValidException erro) {
		Map<String, String> erros = new TreeMap<>(); // ordem alfabética: resposta sempre igual
		for (FieldError campo : erro.getBindingResult().getFieldErrors()) {
			// Dois erros no mesmo campo: juntamos, em vez de mostrar um por vez.
			erros.merge(campo.getField(), campo.getDefaultMessage(),
					(a, b) -> a.compareTo(b) < 0 ? a + "; " + b : b + "; " + a);
		}
		return problema(HttpStatus.BAD_REQUEST, "Dados inválidos", erros);
	}

	/** O JSON não virou objeto: valor de tipo errado ({@code "tipo": "XYZ"}) ou JSON quebrado. */
	@ExceptionHandler(HttpMessageNotReadableException.class)
	ProblemDetail corpoIlegivel(HttpMessageNotReadableException erro) {
		if (erro.getCause() instanceof DatabindException causa && !causa.getPath().isEmpty()
				&& causa.getPath().getLast().getPropertyName() != null) {
			return problema(HttpStatus.BAD_REQUEST, "Dados inválidos",
					Map.of(causa.getPath().getLast().getPropertyName(), "valor inválido"));
		}
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Corpo ausente ou JSON inválido");
	}

	/** Faltou um header obrigatório, como o {@code Idempotency-Key}. */
	@ExceptionHandler(MissingRequestHeaderException.class)
	ProblemDetail semHeader(MissingRequestHeaderException erro) {
		return problema(HttpStatus.BAD_REQUEST, "Dados inválidos", Map.of(erro.getHeaderName(), "header obrigatório"));
	}

	/** O login falhou. Não diz se foi o e-mail ou a senha, de propósito: veja {@code LoginService}. */
	@ExceptionHandler(BadCredentialsException.class)
	ProblemDetail loginErrado(BadCredentialsException erro) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "E-mail ou senha incorretos");
	}

	/** O token de renovação não vale mais. O aplicativo deve mostrar a tela de login. */
	@ExceptionHandler(SessaoInvalidaException.class)
	ProblemDetail sessaoInvalida(SessaoInvalidaException erro) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, erro.getMessage());
	}

	/** 429 Too Many Requests. O {@code Retry-After} diz em segundos quanto esperar; a mensagem diz em minutos. */
	@ExceptionHandler(MuitasTentativasException.class)
	ResponseEntity<ProblemDetail> muitasTentativas(MuitasTentativasException erro) {
		long segundos = Math.max(1, erro.getEspera().toSeconds());
		long minutos = Math.ceilDiv(segundos, 60L); // arredonda para cima: 61 segundos são "2 minutos"
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "" + segundos)
				.body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
						"Muitas tentativas. Tente de novo em " + minutos + (minutos == 1 ? " minuto" : " minutos")));
	}

	/**
	 * 401 Unauthorized: não sabemos quem é. Faltou o token, ele venceu ou foi adulterado. Não dizemos qual dos três:
	 * ajudaria quem está tentando falsificar um. O header diz como se identificar, e o padrão HTTP o exige.
	 */
	@ExceptionHandler(AuthenticationException.class)
	ResponseEntity<ProblemDetail> semLogin(AuthenticationException erro) {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
				.body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,
						"Token ausente, vencido ou inválido. Entre em POST /login"));
	}

	/**
	 * 403 Forbidden: sabemos quem é, e essa pessoa não pode. Entrar de novo não adianta. Dois exemplos: a Ana abrindo a
	 * conta do Beto, e a Ana depositando sem ser ADMIN.
	 */
	@ExceptionHandler(AccessDeniedException.class)
	ProblemDetail semPermissao(AccessDeniedException erro) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Você não tem permissão para isto");
	}

	@ExceptionHandler(NaoEncontradoException.class)
	ProblemDetail naoEncontrado(NaoEncontradoException erro) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, erro.getMessage());
	}

	/** 409 Conflict, e não 400: os dados estão bem escritos, mas não combinam com o que já existe no servidor. */
	@ExceptionHandler(JaCadastradoException.class)
	ProblemDetail jaCadastrado(JaCadastradoException erro) {
		return problema(HttpStatus.CONFLICT, "Usuário já cadastrado", Map.of(erro.getCampo(), "já cadastrado"));
	}

	/**
	 * 422 Unprocessable Content: entendemos o pedido, mas ele quebra uma regra.
	 * <pre>
	 * 400 = o pedido está mal escrito ("value": -5). Sempre estará errado.
	 * 422 = está bem escrito, mas agora não pode ("saldo insuficiente"). Depois de um depósito, poderia.
	 * </pre>
	 */
	@ExceptionHandler(RegraVioladaException.class)
	ProblemDetail regraViolada(RegraVioladaException erro) {
		return problema(HttpStatus.UNPROCESSABLE_CONTENT, "Operação não permitida",
				Map.of(erro.getCampo(), erro.getMessage()));
	}

	/**
	 * A conta ficou trancada por outra operação além do {@code lock_timeout} de 5 segundos, ou o banco desfez um
	 * deadlock. A transação inteira foi desfeita, então nenhum saldo mudou.
	 *
	 * <p>503 Service Unavailable: a culpa não é do pedido, e repetir pode dar certo. O header
	 * {@code Retry-After: 1} sugere esperar 1 segundo. Sem este tratador, sairia um 500 sem explicação.
	 */
	@ExceptionHandler(PessimisticLockingFailureException.class)
	ResponseEntity<ProblemDetail> contaOcupada(PessimisticLockingFailureException erro) {
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header(HttpHeaders.RETRY_AFTER, "1")
				.body(ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
						"Conta ocupada por outra operação. Nada foi alterado; tente de novo"));
	}

	/** O autorizador externo não deu uma resposta que se entenda. Sem o "sim" dele, nenhum dinheiro se move. */
	@ExceptionHandler(AutorizadorForaException.class)
	ResponseEntity<ProblemDetail> autorizadorFora(AutorizadorForaException erro) {
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header(HttpHeaders.RETRY_AFTER, "5")
				.body(ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
						"Não foi possível autorizar a transferência agora. Nada foi alterado; tente de novo"));
	}

	private static ProblemDetail problema(HttpStatus status, String detalhe, Map<String, String> erros) {
		ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
		problema.setProperty("erros", erros);
		return problema;
	}

}
