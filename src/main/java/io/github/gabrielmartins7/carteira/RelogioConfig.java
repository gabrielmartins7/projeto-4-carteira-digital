package io.github.gabrielmartins7.carteira;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * O relógio da aplicação. Quem precisa da hora pede um {@link Clock} no construtor em vez de chamar
 * {@code Instant.now()}: assim um teste pode trocar por um relógio parado e saber exatamente a hora esperada.
 */
@Configuration
class RelogioConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
