package io.github.gabrielmartins7.carteira.autorizador;

/** Não deu para saber se a transferência pode acontecer. Vira 503. */
public class AutorizadorForaException extends RuntimeException {

	AutorizadorForaException(Throwable causa) {
		super("o autorizador não respondeu", causa);
	}

}
