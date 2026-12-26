package io.github.gabrielmartins7.carteira.notificacao;

import java.io.IOException;

import io.github.gabrielmartins7.carteira.ServidorFalso;

/** O serviço de avisos de mentira. Normalmente, aceita tudo com 204. */
public class NotificadorFalso extends ServidorFalso {

	NotificadorFalso() throws IOException {
		super(204, "");
	}

}
