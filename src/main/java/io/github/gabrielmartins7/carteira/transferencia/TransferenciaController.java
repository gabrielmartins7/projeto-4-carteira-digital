package io.github.gabrielmartins7.carteira.transferencia;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class TransferenciaController {

	private final TransferenciaService transferenciaService;

	TransferenciaController(TransferenciaService transferenciaService) {
		this.transferenciaService = transferenciaService;
	}

	/** O endereço e o formato são os do desafio do PicPay. */
	@PostMapping("/transfer")
	@ResponseStatus(HttpStatus.CREATED)
	Comprovante transferir(@Valid @RequestBody PedidoDeTransferencia pedido) {
		return transferenciaService.transferir(pedido);
	}

}
