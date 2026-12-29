package io.github.gabrielmartins7.carteira.login;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** O SHA-256 de um texto: 64 letras e números, sempre as mesmas para o mesmo texto, sem caminho de volta. */
final class HashUtils {

	private HashUtils() {
	}

	/** Exemplo: {@code sha256("abc")} devolve {@code "ba7816bf8f01cfea414140de5dae2223..."}. */
	static String sha256(String texto) {
		try {
			MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(sha256.digest(texto.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException impossivel) {
			throw new IllegalStateException(impossivel); // todo Java é obrigado a ter o SHA-256
		}
	}

}
