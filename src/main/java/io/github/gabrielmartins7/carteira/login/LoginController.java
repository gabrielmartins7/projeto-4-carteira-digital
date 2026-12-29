package io.github.gabrielmartins7.carteira.login;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Login")
@RestController
class LoginController {

	private final LoginService loginService;

	private final SessaoService sessaoService;

	LoginController(LoginService loginService, SessaoService sessaoService) {
		this.loginService = loginService;
		this.sessaoService = sessaoService;
	}

	/**
	 * POST, e não GET: a senha vai no corpo. Na URL, ela ficaria no histórico e nos logs de acesso.
	 *
	 * <p>{@code getRemoteAddr()} é o endereço de quem conectou. Atrás de um proxy, seria sempre o do proxy: veja
	 * {@code server.forward-headers-strategy} no application.properties.
	 */
	@SecurityRequirements
	@Operation(summary = "Troca e-mail e senha pelos tokens")
	@ApiResponse(responseCode = "200", description = "Entrou", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "Falta um campo")
	@ApiResponse(responseCode = "401", description = "E-mail ou senha incorretos")
	@ApiResponse(responseCode = "429", description = "Tentativas demais. O header Retry-After diz quantos segundos esperar")
	@PostMapping("/login")
	TokenDTO entrar(@Valid @RequestBody LoginDTO login, HttpServletRequest pedido) {
		return loginService.entrar(login, pedido.getRemoteAddr());
	}

	/**
	 * Troca o token de renovação por um par novo, sem pedir a senha.
	 *
	 * <p>Não mande o header {@code Authorization} aqui: quem chega é justamente quem tem o token de acesso vencido, e o
	 * Spring recusa um token vencido antes de olhar para onde o pedido vai.
	 */
	@SecurityRequirements
	@Operation(summary = "Troca o token de renovação por um par novo")
	@ApiResponse(responseCode = "200", description = "Renovado. O token de renovação antigo não vale mais", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "Falta o token")
	@ApiResponse(responseCode = "401", description = "A sessão terminou: peça a senha de novo")
	@PostMapping("/login/renovar")
	TokenDTO renovar(@Valid @RequestBody TokenDeRenovacaoDTO pedido) {
		return sessaoService.renovar(pedido.tokenDeRenovacao());
	}

	/** Sai deste aparelho. 204 No Content = deu certo, e não há nada a dizer. */
	@SecurityRequirements
	@Operation(summary = "Sai deste aparelho")
	@ApiResponse(responseCode = "204", description = "Saiu, ou já estava fora")
	@ApiResponse(responseCode = "400", description = "Falta o token")
	@PostMapping("/login/sair")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void sair(@Valid @RequestBody TokenDeRenovacaoDTO pedido) {
		sessaoService.encerrar(pedido.tokenDeRenovacao());
	}

	/** Sai de todos os aparelhos. Este exige o token de acesso, que diz de quem são as sessões. */
	@Operation(summary = "Sai de todos os aparelhos")
	@ApiResponse(responseCode = "204", description = "Todas as sessões terminaram")
	@PostMapping("/login/sair-de-todos")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void sairDeTodos(Authentication autenticacao) {
		sessaoService.encerrarTodas(Long.valueOf(autenticacao.getName()));
	}

}
