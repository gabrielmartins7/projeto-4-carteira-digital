package io.github.gabrielmartins7.carteira;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Cria clientes HTTP que nunca esperam para sempre. Use sempre este, em vez de {@code RestClient.create()}. */
public final class ClienteHttpFactory {

	private ClienteHttpFactory() {
	}

	/**
	 * Sem limite, o padrão é esperar PARA SEMPRE. Se o outro lado travar, cada chamada prende uma thread da nossa
	 * API, até acabarem todas (200 no Tomcat). A partir daí nem a consulta de saldo responde: o problema do
	 * outro virou nosso.
	 */
	public static RestClient comLimites(Duration tempoParaConectar, Duration tempoParaResponder) {
		HttpClient httpClient = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(tempoParaConectar)
				.build();
		JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(httpClient);
		fabrica.setReadTimeout(tempoParaResponder);
		return RestClient.builder().requestFactory(fabrica).build();
	}

}
