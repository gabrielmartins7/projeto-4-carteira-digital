package io.github.gabrielmartins7.carteira.autorizador;

import io.github.gabrielmartins7.carteira.ClienteHttpFactory;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(AutorizadorProperties.class)
class AutorizadorConfig {

	@Bean
	RestClient autorizadorRestClient(AutorizadorProperties propriedades) {
		return ClienteHttpFactory.comLimites(propriedades.tempoParaConectar(), propriedades.tempoParaResponder());
	}

}
