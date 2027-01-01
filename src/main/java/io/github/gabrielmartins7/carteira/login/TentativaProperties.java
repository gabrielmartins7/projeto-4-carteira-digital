package io.github.gabrielmartins7.carteira.login;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * As linhas {@code carteira.tentativas.*} do application.properties.
 *
 * @param porEmail quantas para o mesmo e-mail, vindas do mesmo endereço
 * @param porEndereco quantas do mesmo endereço, somando todos os e-mails
 * @param cadastrosPorEndereco quantos cadastros do mesmo endereço
 * @param janela em quanto tempo a contagem recomeça
 */
@ConfigurationProperties("carteira.tentativas")
public record TentativaProperties(int porEmail, int porEndereco, int cadastrosPorEndereco, Duration janela) {
}
