package io.github.gabrielmartins7.carteira.notificacao;

import java.io.IOException;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/** Troca o serviço de avisos da internet pelo falso em todos os testes. */
@TestConfiguration(proxyBeanMethods = false)
public class NotificadorFalsoConfig {

	@Bean
	NotificadorFalso notificadorFalso() throws IOException {
		return new NotificadorFalso();
	}

	@Bean
	DynamicPropertyRegistrar enderecoDoNotificador(NotificadorFalso notificadorFalso) {
		return registro -> registro.add("carteira.notificacao.url", notificadorFalso::url);
	}

}
