package io.github.gabrielmartins7.carteira.usuario;

import java.util.concurrent.ThreadLocalRandom;

/** Gera documentos que passam na conta dos dígitos, para cada teste ter os seus e não esbarrar nos outros. */
public final class Documentos {

	private Documentos() {
	}

	public static String cpf() {
		return comDigitos("%09d".formatted(ThreadLocalRandom.current().nextInt(1, 999_999_999)), 11);
	}

	public static String cnpj() {
		return comDigitos("%012d".formatted(ThreadLocalRandom.current().nextLong(1, 999_999_999_999L)), 9);
	}

	private static String comDigitos(String base, int maiorPeso) {
		String comUm = base + DocumentoUtils.digito(base, maiorPeso);
		return comUm + DocumentoUtils.digito(comUm, maiorPeso);
	}

}
