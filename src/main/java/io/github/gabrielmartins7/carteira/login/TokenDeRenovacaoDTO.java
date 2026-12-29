package io.github.gabrielmartins7.carteira.login;

import jakarta.validation.constraints.NotBlank;

/**
 * O corpo do {@code POST /login/renovar} e do {@code POST /login/sair}.
 * Exemplo: {@code { "tokenDeRenovacao": "6f1c...-....Qx7Zk..." }}.
 */
public record TokenDeRenovacaoDTO(@NotBlank(message = "informe o token de renovação") String tokenDeRenovacao) {

	/** Vale mais que o token de acesso, porque dura 30 dias. Também não pode ir para o log. */
	@Override
	public String toString() {
		return "TokenDeRenovacaoDTO[token oculto]";
	}

}
