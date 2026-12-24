package io.github.gabrielmartins7.carteira.usuario;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
class SenhaConfig {

	/**
	 * Transforma a senha num hash: dá para conferir se uma senha bate, mas não para voltar do hash à senha.
	 *
	 * <p>Usa BCrypt, que é <b>lento de propósito</b> (dezenas de milissegundos). Para um login, não se nota.
	 * Para quem roubou o banco e quer testar bilhões de senhas, inviabiliza. MD5 e SHA-256 são rápidos demais.
	 *
	 * <p>Cada hash leva um sorteio próprio (o "sal"): duas pessoas com a mesma senha têm hashes diferentes.
	 *
	 * <p>"Delegating": o hash começa com o nome do algoritmo, {@code {bcrypt}$2a$10...}. Se um dia trocarmos,
	 * as senhas antigas continuam funcionando.
	 */
	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

}
