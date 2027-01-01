package io.github.gabrielmartins7.carteira.login;

import io.github.gabrielmartins7.carteira.usuario.PapelEnum;
import jakarta.servlet.DispatcherType;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Quem pode chamar o quê. Tudo passa por aqui ANTES de chegar a um controller. São duas perguntas diferentes:
 * <pre>
 * AUTENTICAÇÃO  quem é você?       sem token ou token inválido   401
 * AUTORIZAÇÃO   você pode isto?    token da Ana na conta do Beto 403
 * </pre>
 */
@Configuration
class SegurancaConfig {

	@Bean
	SecurityFilterChain regrasDeAcesso(HttpSecurity http,
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver handlerExceptionResolver) {
		// Estes erros nascem antes do controller, onde o ErroHandler não os veria. Aqui mandamos para ele, e o
		// 401 e o 403 saem no mesmo formato JSON dos outros erros.
		AuthenticationEntryPoint naoAutenticado = (pedido, resposta, erro) -> handlerExceptionResolver
				.resolveException(pedido, resposta, null, erro);
		AccessDeniedHandler naoAutorizado = (pedido, resposta, erro) -> handlerExceptionResolver
				.resolveException(pedido, resposta, null, erro);

		return http
				.authorizeHttpRequests(regras -> regras
						// Vale a PRIMEIRA regra que casar, de cima para baixo.
						// Quando algo dá 500, o Tomcat faz um pedido interno a /error. Sem esta linha, ele viraria 401.
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						// Só estes são públicos: ninguém tem token antes de se cadastrar e entrar.
						.requestMatchers(HttpMethod.POST, "/usuarios", "/login").permitAll()
						// Aqui quem prova quem é a pessoa é o token de renovação, no corpo.
						.requestMatchers(HttpMethod.POST, "/login/renovar", "/login/sair").permitAll()
						.requestMatchers(HttpMethod.GET, "/actuator/health", "/.well-known/jwks.json").permitAll()
						// A documentação. Ela conta como a API funciona, mas não abre nada: cada chamada continua conferida.
						.requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html",
								"/swagger-ui/**").permitAll()
						// ANTES da regra do dono, que também casa com este endereço. Depois dela, esta nunca seria lida, e a
						// Ana continuaria depositando R$ 1 milhão na própria conta.
						.requestMatchers(HttpMethod.POST, "/usuarios/{id}/depositos").access(soOAdministrador())
						.requestMatchers("/usuarios/{id}/**").access(soODono())
						// Todo o resto exige login. Um endpoint novo nasce fechado: esquecer não abre nada.
						.anyRequest().authenticated())
				// Lê o "Authorization: Bearer ..." e confere com o JwtDecoder do TokenConfig.
				.oauth2ResourceServer(servidor -> servidor
						.jwt(jwt -> { })
						.authenticationEntryPoint(naoAutenticado)
						.accessDeniedHandler(naoAutorizado))
				.exceptionHandling(erros -> erros
						.authenticationEntryPoint(naoAutenticado)
						.accessDeniedHandler(naoAutorizado))
				// A API não guarda quem está logado: cada pedido traz o próprio token.
				.sessionManagement(sessao -> sessao.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				// CSRF = outro site usar o cookie que o navegador manda sozinho. Aqui não há cookie: o token só vai
				// quando o aplicativo o coloca no header. Se um dia o token for para um cookie, religue isto.
				.csrf(AbstractHttpConfigurer::disable)
				.build();
	}

	/**
	 * O {@code {id}} da URL tem que ser o do token. Exemplo com o token da Ana (1):
	 * <pre>
	 * GET /usuarios/1/extrato   pode
	 * GET /usuarios/3/extrato   403
	 * </pre>
	 * A falta desta conferência é a falha nº 1 da lista de segurança de APIs da OWASP (BOLA): o sistema confere o
	 * login, mas não de quem é o dado, e basta trocar o número na URL.
	 *
	 * <p>Um id que não existe também dá 403. Um 404 só para os inexistentes contaria quais existem.
	 */
	private static AuthorizationManager<RequestAuthorizationContext> soODono() {
		return (autenticacao, contexto) -> new AuthorizationDecision(
				// getName() é o "sub" do token. Sem login, seria "anonymousUser", que nunca é igual a um id.
				contexto.getVariables().get("id").equals(autenticacao.get().getName()));
	}

	/**
	 * O token precisa dizer {@code "papel": "ADMIN"}. Exemplo, em {@code POST /usuarios/3/depositos}:
	 * <pre>
	 * token da loja (3, USUARIO)   403   nem na própria conta: o depósito cria dinheiro do nada
	 * token da Ana (1, ADMIN)      200
	 * </pre>
	 * Dá para confiar no papel porque ele está dentro da assinatura: quem trocar USUARIO por ADMIN estraga o token.
	 */
	private static AuthorizationManager<RequestAuthorizationContext> soOAdministrador() {
		return (autenticacao, contexto) -> new AuthorizationDecision(
				// Sem login, a autenticação é de outro tipo (anônima), e o instanceof já responde "não".
				autenticacao.get() instanceof JwtAuthenticationToken token
						&& PapelEnum.ADMIN.name().equals(token.getToken().getClaimAsString("papel")));
	}

}
