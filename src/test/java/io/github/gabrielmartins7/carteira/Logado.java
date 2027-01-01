package io.github.gabrielmartins7.carteira;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Faz o pedido do teste como se a pessoa já tivesse entrado. Exemplo: {@code get("/usuarios/1").with(Logado.como(1))}.
 *
 * <p>Pula só a criação do token (o BCrypt é lento). As regras de acesso continuam valendo. Quem testa o caminho
 * inteiro, com token de verdade, é o {@code LoginApiTest}.
 */
public final class Logado {

	private Logado() {
	}

	public static RequestPostProcessor como(long usuarioId) {
		return jwt().jwt(token -> token.subject(String.valueOf(usuarioId)));
	}

	/** O mesmo, com {@code "papel": "ADMIN"} no token. Exemplo: {@code post("/usuarios/3/depositos").with(Logado.comoAdmin(1))}. */
	public static RequestPostProcessor comoAdmin(long usuarioId) {
		return jwt().jwt(token -> token.subject(String.valueOf(usuarioId)).claim("papel", "ADMIN"));
	}

}
