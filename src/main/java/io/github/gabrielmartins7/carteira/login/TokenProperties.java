package io.github.gabrielmartins7.carteira.login;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * As linhas {@code carteira.token.*} do application.properties.
 *
 * @param chavePrivada RSA de 2048 bits ou mais, em Base64; vazia = sorteia uma a cada subida
 * @param validade por quanto tempo o token de acesso vale
 */
@ConfigurationProperties("carteira.token")
public record TokenProperties(String chavePrivada, Duration validade) {

	/** O toString automático mostraria a chave, e com ela qualquer um cria token de qualquer usuário. */
	@Override
	public String toString() {
		return "TokenProperties[chave oculta, validade=" + validade + "]";
	}

}
