package io.github.gabrielmartins7.carteira.login;

import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

/** O segredo que assina os tokens, quem os cria (encoder) e quem os confere (decoder). */
@Configuration
@EnableConfigurationProperties(TokenProperties.class)
class TokenConfig {

	/** Vai dentro do token ("iss"), e só aceitamos os que dizem isto. */
	static final String EMISSOR = "carteira-digital";

	private static final Logger LOG = LoggerFactory.getLogger(TokenConfig.class);

	/** 256 bits, o mínimo do HS256. Menos que isso, dá para descobrir o segredo por tentativa. */
	private static final int TAMANHO_MINIMO = 32;

	/**
	 * Quem tem este segredo cria um token de QUALQUER usuário. Por isso ele não está no código: o repositório é
	 * público. Sem segredo configurado, sorteamos um. Consequência: ao reiniciar a API, todos entram de novo.
	 */
	@Bean
	SecretKey segredoDoToken(TokenProperties propriedades) {
		byte[] segredo;
		if (StringUtils.hasText(propriedades.segredo())) {
			segredo = Base64.getDecoder().decode(propriedades.segredo().strip());
			if (segredo.length < TAMANHO_MINIMO) {
				// Melhor nem subir do que subir insegura.
				throw new IllegalStateException("carteira.token.segredo precisa de pelo menos 32 bytes, em Base64");
			}
		}
		else {
			segredo = new byte[TAMANHO_MINIMO];
			new SecureRandom().nextBytes(segredo); // sorteio para segurança; o Random comum é previsível
			LOG.info("Sem CARTEIRA_TOKEN_SEGREDO: segredo sorteado. Os tokens param de valer quando a API reiniciar");
		}
		return new SecretKeySpec(segredo, "HmacSHA256");
	}

	@Bean
	JwtEncoder jwtEncoder(SecretKey segredoDoToken) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(segredoDoToken));
	}

	/**
	 * Confere o token de cada pedido: assinatura, validade e emissor.
	 *
	 * <p>O algoritmo é fixo de propósito. O cabeçalho do token diz qual foi usado, mas quem escreve o cabeçalho é
	 * quem manda o token. Um ataque antigo era mandar {@code "alg":"none"}, "sem assinatura", e ser aceito.
	 */
	@Bean
	JwtDecoder jwtDecoder(SecretKey segredoDoToken) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(segredoDoToken).macAlgorithm(MacAlgorithm.HS256).build();
		// O padrão tolera 60 segundos além da validade, para relógios um pouco diferentes entre servidores.
		decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(EMISSOR));
		return decoder;
	}

}
