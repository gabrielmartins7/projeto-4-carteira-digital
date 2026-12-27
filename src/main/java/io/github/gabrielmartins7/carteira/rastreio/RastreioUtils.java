package io.github.gabrielmartins7.carteira.rastreio;

import java.util.UUID;

import org.slf4j.MDC;

/** Lê o número do pedido atual, posto pelo {@link RastreioFilter}. */
public final class RastreioUtils {

	/** O mesmo nome está no {@code logging.pattern.correlation} do application.properties. */
	static final String CHAVE = "rastreioId";

	private RastreioUtils() {
	}

	/** Nulo fora de um pedido HTTP. Exemplo: um teste que chama o service direto. */
	public static UUID atual() {
		String rastreioId = MDC.get(CHAVE);
		return rastreioId == null ? null : UUID.fromString(rastreioId);
	}

}
