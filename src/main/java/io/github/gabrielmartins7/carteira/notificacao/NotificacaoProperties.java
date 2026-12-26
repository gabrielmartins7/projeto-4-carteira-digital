package io.github.gabrielmartins7.carteira.notificacao;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** As linhas {@code carteira.notificacao.*} do application.properties. */
@ConfigurationProperties("carteira.notificacao")
record NotificacaoProperties(URI url, Duration tempoParaConectar, Duration tempoParaResponder) {
}
