package io.github.gabrielmartins7.carteira.login;

/**
 * A resposta do login e da renovação. Exemplo:
 * <pre>
 * { "token": "eyJhbGciOi...", "tipo": "Bearer", "expiraEmSegundos": 900, "tokenDeRenovacao": "6f1c...-....Qx7Zk..." }
 * </pre>
 *
 * @param tipo como usar: o header dos próximos pedidos é {@code Authorization: Bearer eyJhbGciOi...}. "Bearer" quer
 * dizer "portador": quem tiver o token é tratado como o dono, igual a dinheiro em espécie
 * @param tokenDeRenovacao só serve para o {@code POST /login/renovar} e o {@code POST /login/sair}. Guarde-o no cofre do
 * aparelho, e nunca o envie em outros pedidos
 */
public record TokenDTO(String token, String tipo, long expiraEmSegundos, String tokenDeRenovacao) {

	/** Os tokens valem como uma senha enquanto não vencem, então também não podem ir para o log. */
	@Override
	public String toString() {
		return "TokenDTO[tokens ocultos]";
	}

}
