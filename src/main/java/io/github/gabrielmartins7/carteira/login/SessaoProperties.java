package io.github.gabrielmartins7.carteira.login;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * As linhas {@code carteira.sessao.*} do application.properties.
 *
 * @param validade quanto tempo sem usar o aplicativo até precisar da senha de novo
 * @param tolerancia por quanto tempo o token de renovação anterior ainda é aceito
 */
@ConfigurationProperties("carteira.sessao")
public record SessaoProperties(Duration validade, Duration tolerancia) {
}
