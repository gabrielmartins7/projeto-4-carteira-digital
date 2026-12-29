package io.github.gabrielmartins7.carteira.login;

/** O token de renovação não vale. Vira 401, sempre com a mesma mensagem: não contamos se venceu, se saiu ou se nunca existiu. */
public class SessaoInvalidaException extends RuntimeException {

	SessaoInvalidaException() {
		super("Sua sessão terminou. Entre de novo");
	}

}
