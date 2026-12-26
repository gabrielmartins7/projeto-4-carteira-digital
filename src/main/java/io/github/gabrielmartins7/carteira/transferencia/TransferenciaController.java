package io.github.gabrielmartins7.carteira.transferencia;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class TransferenciaController {

	private final TransferenciaService transferenciaService;

	TransferenciaController(TransferenciaService transferenciaService) {
		this.transferenciaService = transferenciaService;
	}

	/**
	 * O endereço e o corpo são os do desafio do PicPay. O header {@code Idempotency-Key} é nosso, com o nome
	 * que o mercado usa: um UUID novo por pagamento, repetido em todas as tentativas daquele pagamento.
	 *
	 * <p>A repetição devolve a mesma resposta 201 da primeira vez, e quem perdeu a original segue como se nada
	 * tivesse acontecido. {@code Idempotent-Replayed: true} só serve para investigar.
	 *
	 * <p>O {@code payer} vem no corpo, então a regra da URL não alcança: a conferência do dono é aqui. O contrato
	 * do desafio obriga a receber o {@code payer}. Se fosse nosso, nem pediríamos: quem paga é o dono do token.
	 *
	 * @param autenticacao quem fez login; o Spring preenche, e {@code getName()} é o id que está no token
	 */
	@PostMapping("/transfer")
	ResponseEntity<ComprovanteDTO> transferir(@RequestHeader("Idempotency-Key") UUID chave,
			@Valid @RequestBody PedidoDeTransferenciaDTO pedido, Authentication autenticacao) {
		if (!pedido.payer().toString().equals(autenticacao.getName())) {
			throw new AccessDeniedException("payer não é o dono do token");
		}
		ResultadoDaTransferenciaDTO resultado = transferenciaService.transferir(pedido, chave);
		ResponseEntity.BodyBuilder resposta = ResponseEntity.status(HttpStatus.CREATED);
		if (resultado.repetida()) {
			resposta.header("Idempotent-Replayed", "true");
		}
		return resposta.body(resultado.comprovante());
	}

}
