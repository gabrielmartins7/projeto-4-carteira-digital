package io.github.gabrielmartins7.carteira.login;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

/**
 * As chaves do token, quem o cria (encoder) e quem o confere (decoder).
 *
 * <p><b>Por que duas chaves, e não um segredo só?</b> O serviço de notificações também precisa conferir o token.
 * <pre>
 * um segredo (HS256)      quem confere também consegue CRIAR. O segredo teria que ser copiado para cada sistema
 * par de chaves (RS256)   a PRIVADA cria e nunca sai daqui. A PÚBLICA só confere, e qualquer um pode ter
 * </pre>
 * É como um carimbo e o desenho dele: conhecer o desenho deixa reconhecer um documento, mas não carimbar outro.
 */
@Configuration
@EnableConfigurationProperties({TokenProperties.class, SessaoProperties.class, TentativaProperties.class})
class TokenConfig {

	/** Vai dentro do token ("iss"), e só aceitamos os que dizem isto. */
	static final String EMISSOR = "carteira-digital";

	private static final Logger LOG = LoggerFactory.getLogger(TokenConfig.class);

	/** O mínimo aceito para RSA. Menos que isso, dá para descobrir a privada a partir da pública. */
	private static final int TAMANHO_MINIMO = 2048;

	/**
	 * O par de chaves. Quem tem a privada cria um token de QUALQUER usuário, e por isso ela não está no código: o
	 * repositório é público. Sem chave configurada, sorteamos um par. Consequência: ao reiniciar, todos entram de novo.
	 */
	@Bean
	RSAKey chaveDoToken(TokenProperties propriedades) {
		try {
			if (!StringUtils.hasText(propriedades.chavePrivada())) {
				LOG.info("Sem CARTEIRA_TOKEN_CHAVE_PRIVADA: chave sorteada. Os tokens param de valer quando a API reiniciar");
				return new RSAKeyGenerator(TAMANHO_MINIMO).keyIDFromThumbprint(true).generate();
			}
			return ler(propriedades.chavePrivada().strip());
		}
		catch (IllegalArgumentException | GeneralSecurityException | JOSEException | ClassCastException erro) {
			// Sem a causa, de propósito: a mensagem dela poderia mostrar um pedaço da chave no log.
			throw new IllegalStateException("carteira.token.chave-privada precisa ser uma chave RSA (PKCS#8) em Base64");
		}
	}

	/** A pública não precisa ser configurada: os números dela estão dentro da privada. */
	private static RSAKey ler(String base64) throws GeneralSecurityException, JOSEException {
		KeyFactory fabrica = KeyFactory.getInstance("RSA");
		var privada = (RSAPrivateCrtKey) fabrica.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
		if (privada.getModulus().bitLength() < TAMANHO_MINIMO) {
			// Melhor nem subir do que subir insegura.
			throw new IllegalStateException("carteira.token.chave-privada precisa de pelo menos 2048 bits");
		}
		var publica = (RSAPublicKey) fabrica
				.generatePublic(new RSAPublicKeySpec(privada.getModulus(), privada.getPublicExponent()));
		return new RSAKey.Builder(publica).privateKey(privada).keyIDFromThumbprint().build();
	}

	@Bean
	JwtEncoder jwtEncoder(RSAKey chaveDoToken) {
		return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(chaveDoToken)));
	}

	/**
	 * Confere o token de cada pedido: assinatura, validade e emissor.
	 *
	 * <p>O algoritmo é fixo de propósito. O cabeçalho do token diz qual foi usado, mas quem escreve o cabeçalho é
	 * quem manda o token. Dois ataques conhecidos dependem de acreditar nele:
	 * <pre>
	 * "alg":"none"    "este não tem assinatura, pode aceitar"
	 * "alg":"HS256"   assina com a chave PÚBLICA, que todos têm, como se ela fosse um segredo
	 * </pre>
	 */
	@Bean
	JwtDecoder jwtDecoder(RSAKey chaveDoToken) throws JOSEException {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(chaveDoToken.toRSAPublicKey())
				.signatureAlgorithm(SignatureAlgorithm.RS256).build();
		// O padrão tolera 60 segundos além da validade, para relógios um pouco diferentes entre servidores.
		decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(EMISSOR));
		return decoder;
	}

}
