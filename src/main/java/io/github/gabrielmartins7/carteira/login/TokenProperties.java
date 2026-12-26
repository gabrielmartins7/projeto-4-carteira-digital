package io.github.gabrielmartins7.carteira.login;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * As linhas {@code carteira.token.*} do application.properties.
 *
 * @param segredo em Base64, com pelo menos 32 bytes; vazio = sorteia um a cada subida
 * @param validade por quanto tempo o token vale
 */
@ConfigurationProperties("carteira.token")
public record TokenProperties(String segredo, Duration validade) {

	/** O toString automático mostraria o segredo, e com ele qualquer um cria token de qualquer usuário. */
	@Override
	public String toString() {
		return "TokenProperties[segredo oculto, validade=" + validade + "]";
	}

}
