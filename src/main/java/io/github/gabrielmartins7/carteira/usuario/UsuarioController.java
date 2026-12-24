package io.github.gabrielmartins7.carteira.usuario;

import java.net.URI;

import io.github.gabrielmartins7.carteira.conta.ContaDetalhe;
import io.github.gabrielmartins7.carteira.conta.ContaService;
import io.github.gabrielmartins7.carteira.conta.Deposito;
import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * ATENÇÃO: ainda não há login. Qualquer um vê o saldo de qualquer um, e isso só pode ficar assim porque a
 * API roda na sua máquina, com dados fictícios. A etapa 9 resolve.
 */
@RestController
@RequestMapping("/usuarios")
class UsuarioController {

	private final UsuarioService usuarioService;

	private final ContaService contaService;

	UsuarioController(UsuarioService usuarioService, ContaService contaService) {
		this.usuarioService = usuarioService;
		this.contaService = contaService;
	}

	/** 201 Created, com o header {@code Location: /usuarios/1}, o endereço do que foi criado. */
	@PostMapping
	ResponseEntity<UsuarioDetalhe> cadastrar(@Valid @RequestBody CadastroDeUsuario cadastro) {
		UsuarioDetalhe usuario = usuarioService.cadastrar(cadastro);
		return ResponseEntity.created(URI.create("/usuarios/" + usuario.id())).body(usuario);
	}

	@GetMapping("/{id}")
	UsuarioDetalhe buscar(@PathVariable Long id) {
		return usuarioService.buscar(id);
	}

	/** Exemplo de resposta: {@code { "usuarioId": 1, "saldo": 0.00 }}. */
	@GetMapping("/{id}/conta")
	ContaDetalhe conta(@PathVariable Long id) {
		return contaService.buscarPorUsuario(id);
	}

	/** Devolve a conta com o saldo novo. */
	@PostMapping("/{id}/depositos")
	ContaDetalhe depositar(@PathVariable Long id, @Valid @RequestBody Deposito deposito) {
		return contaService.depositar(id, deposito);
	}

}
