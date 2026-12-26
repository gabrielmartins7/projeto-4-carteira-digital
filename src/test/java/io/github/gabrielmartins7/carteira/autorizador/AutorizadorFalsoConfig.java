package io.github.gabrielmartins7.carteira.autorizador;

import java.io.IOException;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/** Troca o autorizador da internet pelo falso em todos os testes. */
@TestConfiguration(proxyBeanMethods = false)
public class AutorizadorFalsoConfig {

	@Bean
	AutorizadorFalso autorizadorFalso() throws IOException {
		return new AutorizadorFalso();
	}

	/** A porta só é conhecida depois de subir, então a propriedade é preenchida aqui, e não num arquivo. */
	@Bean
	DynamicPropertyRegistrar enderecoDoAutorizador(AutorizadorFalso autorizadorFalso) {
		return registro -> registro.add("carteira.autorizador.url", autorizadorFalso::url);
	}

}
