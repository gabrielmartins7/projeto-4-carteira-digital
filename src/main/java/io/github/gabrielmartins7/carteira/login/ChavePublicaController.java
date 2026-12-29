package io.github.gabrielmartins7.carteira.login;

import java.util.Map;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Publica a chave que CONFERE os tokens, para outros sistemas saberem se um token é mesmo da carteira.
 *
 * <p>O endereço e o formato (JWKS) são um padrão: o Spring do serviço de notificações lê sozinho. Exemplo:
 * <pre>
 * { "keys": [ { "kty": "RSA", "kid": "x9Kf...", "n": "0vx7ago...", "e": "AQAB" } ] }
 * </pre>
 * {@code kid} é o nome da chave, e vai no cabeçalho de cada token. Quando a chave troca, quem confere vê um nome que não
 * conhece e busca de novo aqui.
 */
@Tag(name = "Login")
@RestController
class ChavePublicaController {

	private final Map<String, Object> chaves;

	ChavePublicaController(RSAKey chaveDoToken) {
		// toPublicJWK() tira a parte privada. Sem ele, publicaríamos o poder de criar token de qualquer pessoa.
		this.chaves = new JWKSet(chaveDoToken.toPublicJWK()).toJSONObject();
	}

	@SecurityRequirements
	@Operation(summary = "A chave pública que confere os tokens")
	@ApiResponse(responseCode = "200", description = "No formato JWKS", useReturnTypeSchema = true)
	@GetMapping("/.well-known/jwks.json")
	Map<String, Object> chaves() {
		return chaves;
	}

}
