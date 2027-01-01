package io.github.gabrielmartins7.carteira.usuario;

import java.net.URI;

import io.github.gabrielmartins7.carteira.conta.ContaDetalheDTO;
import io.github.gabrielmartins7.carteira.conta.ContaService;
import io.github.gabrielmartins7.carteira.conta.DepositoDTO;
import io.github.gabrielmartins7.carteira.conta.ExtratoDTO;
import io.github.gabrielmartins7.carteira.login.TentativaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cadastrar é público. Depositar é só do administrador. Todo o resto exige o token do próprio dono do {@code {id}}. Quem confere é o
 * {@code SegurancaConfig}, pela URL, antes de chegar aqui: um método novo com {@code /{id}} já nasce protegido.
 */
@Tag(name = "Usuário e conta")
@RestController
@RequestMapping("/usuarios")
class UsuarioController {

	private static final Logger LOG = LoggerFactory.getLogger(UsuarioController.class);

	private final UsuarioService usuarioService;

	private final ContaService contaService;

	private final TentativaService tentativaService;

	UsuarioController(UsuarioService usuarioService, ContaService contaService, TentativaService tentativaService) {
		this.usuarioService = usuarioService;
		this.contaService = contaService;
		this.tentativaService = tentativaService;
	}

	/** 201 Created, com o header {@code Location: /usuarios/1}, o endereço do que foi criado. {@code pedido} diz de que endereço de internet veio. */
	@SecurityRequirements
	@Operation(summary = "Cadastra e abre a conta, com saldo zero")
	@ApiResponse(responseCode = "201", description = "Cadastrado", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "O campo erros diz o problema de cada campo")
	@ApiResponse(responseCode = "409", description = "O documento ou o e-mail já existe")
	@ApiResponse(responseCode = "429", description = "Cadastros demais. O header Retry-After diz quantos segundos esperar")
	@PostMapping
	ResponseEntity<UsuarioDetalheDTO> cadastrar(@Valid @RequestBody CadastroDeUsuarioDTO cadastro,
			HttpServletRequest pedido) {
		tentativaService.registrarCadastro(pedido.getRemoteAddr()); // antes do BCrypt, que é a parte cara
		UsuarioDetalheDTO usuario = usuarioService.cadastrar(cadastro);
		return ResponseEntity.created(URI.create("/usuarios/" + usuario.id())).body(usuario);
	}

	@Operation(summary = "Os dados do usuário")
	@ApiResponse(responseCode = "200", description = "Com o CPF parcialmente escondido", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "403", description = "A conta é de outra pessoa")
	@GetMapping("/{id}")
	UsuarioDetalheDTO buscar(@PathVariable Long id) {
		return usuarioService.buscar(id);
	}

	/** Exemplo de resposta: {@code { "usuarioId": 1, "saldo": 0.00 }}. */
	@Operation(summary = "O saldo")
	@ApiResponse(responseCode = "200", description = "Em reais", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "403", description = "A conta é de outra pessoa")
	@GetMapping("/{id}/conta")
	ContaDetalheDTO conta(@PathVariable Long id) {
		return contaService.buscarPorUsuario(id);
	}

	/**
	 * Devolve a conta com o saldo novo. Cria dinheiro do nada, por isso só o administrador pode: veja
	 * {@code SegurancaConfig}. O log guarda quem depositou, só com os ids. Exemplo: {@code Depósito na conta do usuário 3,
	 * pelo administrador 1}.
	 */
	@Operation(summary = "Deposita (simulação, só para o administrador)")
	@ApiResponse(responseCode = "200", description = "Com o saldo novo", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "Valor inválido")
	@ApiResponse(responseCode = "403", description = "Só o administrador deposita")
	@ApiResponse(responseCode = "404", description = "O usuário não existe")
	@ApiResponse(responseCode = "503", description = "Conta ocupada. Nada foi alterado; tente de novo")
	@PostMapping("/{id}/depositos")
	ContaDetalheDTO depositar(@PathVariable Long id, @Valid @RequestBody DepositoDTO deposito, Authentication autenticacao) {
		ContaDetalheDTO conta = contaService.depositar(id, deposito);
		LOG.info("Depósito na conta do usuário {}, pelo administrador {}", id, autenticacao.getName());
		return conta;
	}

	/**
	 * O extrato, do mais novo para o mais velho. Exemplo: {@code /usuarios/1/extrato?tamanho=2}. Para continuar,
	 * repita com o {@code proximo} da resposta: {@code ?tamanho=2&antesDe=57}.
	 *
	 * <p>O limite de 100 impede que um pedido só carregue milhões de linhas.
	 */
	@Operation(summary = "O extrato, do mais novo para o mais velho")
	@ApiResponse(responseCode = "200", description = "Para continuar, repita com o proximo em antesDe", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "400", description = "Tamanho fora de 1 a 100")
	@ApiResponse(responseCode = "403", description = "A conta é de outra pessoa")
	@GetMapping("/{id}/extrato")
	ExtratoDTO extrato(@PathVariable Long id, @RequestParam(defaultValue = "" + Long.MAX_VALUE) long antesDe,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int tamanho) {
		return contaService.extrato(id, antesDe, tamanho);
	}

}
