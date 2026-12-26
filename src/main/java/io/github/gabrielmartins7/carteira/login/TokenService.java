package io.github.gabrielmartins7.carteira.login;

import java.time.Clock;
import java.time.Instant;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** Cria o token de quem acabou de entrar. */
@Service
public class TokenService {

	private final JwtEncoder jwtEncoder;

	private final TokenProperties tokenProperties;

	private final Clock clock;

	TokenService(JwtEncoder jwtEncoder, TokenProperties tokenProperties, Clock clock) {
		this.jwtEncoder = jwtEncoder;
		this.tokenProperties = tokenProperties;
		this.clock = clock;
	}

	/**
	 * Cria um JWT (JSON Web Token), que tem três partes separadas por ponto:
	 * <pre>
	 * eyJhbGciOiJIUzI1NiJ9 . eyJzdWIiOiIxIiwiZXhwIjoxNzY3... . 3n0dQb8x...
	 * cabeçalho              conteúdo                          assinatura
	 * {"alg":"HS256"}        {"sub":"1","exp":1767...}         feita com o segredo que só a API tem
	 * </pre>
	 * O conteúdo NÃO é secreto: qualquer um que tenha o token lê. O que ninguém consegue é ALTERAR: trocar
	 * {@code "sub":"1"} por {@code "sub":"3"} estraga a assinatura. Por isso, só o id vai aqui: nem nome, nem CPF.
	 *
	 * <p>A API não guarda o token em lugar nenhum. Conferir a assinatura basta para saber quem é, sem consultar o
	 * banco. O preço: não dá para cancelar um token antes de ele vencer. Por isso ele dura pouco.
	 */
	public TokenDTO criar(Long usuarioId) {
		Instant agora = clock.instant();
		JwtClaimsSet conteudo = JwtClaimsSet.builder()
				.issuer(TokenConfig.EMISSOR)
				.subject(usuarioId.toString()) // "sub", o dono do token
				.issuedAt(agora)
				.expiresAt(agora.plus(tokenProperties.validade()))
				.build();
		JwsHeader cabecalho = JwsHeader.with(MacAlgorithm.HS256).build();
		String token = jwtEncoder.encode(JwtEncoderParameters.from(cabecalho, conteudo)).getTokenValue();
		return new TokenDTO(token, "Bearer", tokenProperties.validade().toSeconds());
	}

}
