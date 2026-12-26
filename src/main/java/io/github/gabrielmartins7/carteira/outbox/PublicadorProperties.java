package io.github.gabrielmartins7.carteira.outbox;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** As linhas {@code carteira.outbox.*} do application.properties. */
@ConfigurationProperties("carteira.outbox")
record PublicadorProperties(int lote, Duration tempoParaConfirmar, Duration guardarPor) {
}
