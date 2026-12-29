package io.github.gabrielmartins7.carteira.login;

import java.time.Clock;
import java.time.Instant;

import io.github.gabrielmartins7.carteira.usuario.UsuarioDomain;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** Cria o token de acesso, o que vai em todo pedido. O de renovação é do {@link SessaoService}. */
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
	 * eyJhbGciOiJSUzI1NiJ9 . eyJzdWIiOiIxIiwiZXhwIjoxNzY3... . 3n0dQb8x...
	 * cabeçalho              conteúdo                          assinatura
	 * {"alg":"RS256"}        {"sub":"1","papel":"USUARIO"...}  feita com a chave privada, que só a carteira tem
	 * </pre>
	 * O conteúdo NÃO é secreto: qualquer um que tenha o token lê. O que ninguém consegue é ALTERAR: trocar
	 * {@code "sub":"1"} por {@code "sub":"3"} estraga a assinatura. Por isso, só o id e o papel vão aqui: nem nome,
	 * nem CPF. Trocar {@code USUARIO} por {@code ADMIN} também estraga.
	 *
	 * <p>A API não guarda o token em lugar nenhum. Conferir a assinatura basta para saber quem é, sem consultar o
	 * banco. O preço: não dá para cancelar um token antes de ele vencer. Por isso ele dura só 15 minutos, e quem
	 * mantém a pessoa logada é o token de renovação, que dá para cancelar. Vale para o papel também: quem deixa de ser
	 * ADMIN continua sendo até o token vencer.
	 */
	public TokenDTO criar(UsuarioDomain usuario, String tokenDeRenovacao) {
		Instant agora = clock.instant();
		JwtClaimsSet conteudo = JwtClaimsSet.builder()
				.issuer(TokenConfig.EMISSOR)
				.subject(usuario.getId().toString()) // "sub", o dono do token
				.claim("papel", usuario.getPapel().name()) // o serviço de notificações lê este nome
				.issuedAt(agora)
				.expiresAt(agora.plus(tokenProperties.validade()))
				.build();
		JwsHeader cabecalho = JwsHeader.with(SignatureAlgorithm.RS256).build();
		String token = jwtEncoder.encode(JwtEncoderParameters.from(cabecalho, conteudo)).getTokenValue();
		return new TokenDTO(token, "Bearer", tokenProperties.validade().toSeconds(), tokenDeRenovacao);
	}

}
