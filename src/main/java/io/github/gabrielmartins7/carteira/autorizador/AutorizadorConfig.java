package io.github.gabrielmartins7.carteira.autorizador;

import java.net.http.HttpClient;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(AutorizadorProperties.class)
class AutorizadorConfig {

	/**
	 * O cliente HTTP com os dois limites de tempo.
	 *
	 * <p>Sem limite, o padrão é esperar PARA SEMPRE. Se o autorizador travar, cada pagamento prende uma thread
	 * da nossa API, até acabarem todas (200 no Tomcat). A partir daí nem a consulta de saldo responde: o
	 * problema do outro virou nosso.
	 */
	@Bean
	RestClient autorizadorRestClient(AutorizadorProperties propriedades) {
		HttpClient httpClient = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(propriedades.tempoParaConectar())
				.build();
		JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(httpClient);
		fabrica.setReadTimeout(propriedades.tempoParaResponder());
		return RestClient.builder().requestFactory(fabrica).build();
	}

}
