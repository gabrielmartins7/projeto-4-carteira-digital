package io.github.gabrielmartins7.carteira.login;

import java.time.Duration;

/** Tentaram entrar vezes demais. Vira 429. */
public class MuitasTentativasException extends RuntimeException {

	private final Duration espera;

	MuitasTentativasException(Duration espera) {
		super("Muitas tentativas de login");
		this.espera = espera;
	}

	/** Quanto falta para poder tentar de novo. */
	public Duration getEspera() {
		return espera;
	}

}
