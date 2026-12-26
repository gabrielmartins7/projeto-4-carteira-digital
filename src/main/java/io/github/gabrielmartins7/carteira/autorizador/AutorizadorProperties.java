package io.github.gabrielmartins7.carteira.autorizador;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * As linhas {@code carteira.autorizador.*} do application.properties, já convertidas: "2s" vira
 * {@link Duration}, e um endereço mal escrito impede a API de subir, em vez de falhar no primeiro pagamento.
 *
 * @param url para onde perguntar
 * @param tempoParaConectar quanto esperar até o outro lado atender
 * @param tempoParaResponder quanto esperar pela resposta depois disso
 */
@ConfigurationProperties("carteira.autorizador")
record AutorizadorProperties(URI url, Duration tempoParaConectar, Duration tempoParaResponder) {
}
