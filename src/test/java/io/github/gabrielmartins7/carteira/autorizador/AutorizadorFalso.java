package io.github.gabrielmartins7.carteira.autorizador;

import java.io.IOException;

import io.github.gabrielmartins7.carteira.ServidorFalso;

/** O autorizador de mentira. Normalmente, autoriza tudo. */
public class AutorizadorFalso extends ServidorFalso {

	public static final String PODE = "{\"status\":\"success\",\"data\":{\"authorization\":true}}";

	public static final String NAO_PODE = "{\"status\":\"fail\",\"data\":{\"authorization\":false}}";

	AutorizadorFalso() throws IOException {
		super(200, PODE);
	}

}
