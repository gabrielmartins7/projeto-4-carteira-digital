package io.github.gabrielmartins7.carteira.login;

/**
 * A resposta do login. Exemplo: {@code { "token": "eyJhbGciOi...", "tipo": "Bearer", "expiraEmSegundos": 1800 }}.
 *
 * @param tipo como usar: o header dos próximos pedidos é {@code Authorization: Bearer eyJhbGciOi...}. "Bearer" quer
 * dizer "portador": quem tiver o token é tratado como o dono, igual a dinheiro em espécie
 */
public record TokenDTO(String token, String tipo, long expiraEmSegundos) {

	/** O token vale como uma senha enquanto não vence, então também não pode ir para o log. */
	@Override
	public String toString() {
		return "TokenDTO[token oculto]";
	}

}
