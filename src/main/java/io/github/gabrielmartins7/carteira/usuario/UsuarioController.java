package io.github.gabrielmartins7.carteira.usuario;

import java.net.URI;

import io.github.gabrielmartins7.carteira.conta.ContaDetalheDTO;
import io.github.gabrielmartins7.carteira.conta.ContaService;
import io.github.gabrielmartins7.carteira.conta.DepositoDTO;
import io.github.gabrielmartins7.carteira.conta.ExtratoDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cadastrar é público. Todo o resto exige o token do próprio dono do {@code {id}}. Quem confere é o
 * {@code SegurancaConfig}, pela URL, antes de chegar aqui: um método novo com {@code /{id}} já nasce protegido.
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
	ResponseEntity<UsuarioDetalheDTO> cadastrar(@Valid @RequestBody CadastroDeUsuarioDTO cadastro) {
		UsuarioDetalheDTO usuario = usuarioService.cadastrar(cadastro);
		return ResponseEntity.created(URI.create("/usuarios/" + usuario.id())).body(usuario);
	}

	@GetMapping("/{id}")
	UsuarioDetalheDTO buscar(@PathVariable Long id) {
		return usuarioService.buscar(id);
	}

	/** Exemplo de resposta: {@code { "usuarioId": 1, "saldo": 0.00 }}. */
	@GetMapping("/{id}/conta")
	ContaDetalheDTO conta(@PathVariable Long id) {
		return contaService.buscarPorUsuario(id);
	}

	/** Devolve a conta com o saldo novo. */
	@PostMapping("/{id}/depositos")
	ContaDetalheDTO depositar(@PathVariable Long id, @Valid @RequestBody DepositoDTO deposito) {
		return contaService.depositar(id, deposito);
	}

	/**
	 * O extrato, do mais novo para o mais velho. Exemplo: {@code /usuarios/1/extrato?tamanho=2}. Para continuar,
	 * repita com o {@code proximo} da resposta: {@code ?tamanho=2&antesDe=57}.
	 *
	 * <p>O limite de 100 impede que um pedido só carregue milhões de linhas.
	 */
	@GetMapping("/{id}/extrato")
	ExtratoDTO extrato(@PathVariable Long id, @RequestParam(defaultValue = "" + Long.MAX_VALUE) long antesDe,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int tamanho) {
		return contaService.extrato(id, antesDe, tamanho);
	}

}
