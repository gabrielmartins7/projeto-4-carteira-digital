package io.github.gabrielmartins7.carteira.login;

import java.util.Locale;

import jakarta.validation.constraints.NotBlank;

/** O corpo do {@code POST /login}. Exemplo: {@code { "email": "ana@exemplo.com", "senha": "uma-senha-boa" }}. */
public record LoginDTO(

		@NotBlank(message = "informe o e-mail") String email,

		@NotBlank(message = "informe a senha") String senha) {

	/** O mesmo ajuste do cadastro: quem digita " Ana@Exemplo.com " também entra. */
	public LoginDTO {
		email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
	}

	/** O toString automático mostraria a senha se alguém escrevesse este objeto no log. */
	@Override
	public String toString() {
		return "LoginDTO[e-mail e senha ocultos]";
	}

}
