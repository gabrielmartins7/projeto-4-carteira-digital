package io.github.gabrielmartins7.carteira.transferencia;

import java.time.Clock;
import java.util.List;

import io.github.gabrielmartins7.carteira.conta.Conta;
import io.github.gabrielmartins7.carteira.conta.ContaRepository;
import io.github.gabrielmartins7.carteira.conta.ContaService;
import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import io.github.gabrielmartins7.carteira.usuario.TipoUsuario;
import io.github.gabrielmartins7.carteira.usuario.Usuario;
import io.github.gabrielmartins7.carteira.usuario.UsuarioRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferenciaService {

	private final UsuarioRepository usuarioRepository;

	private final ContaRepository contaRepository;

	private final ContaService contaService;

	private final TransferenciaRepository transferenciaRepository;

	private final Clock clock;

	TransferenciaService(UsuarioRepository usuarioRepository, ContaRepository contaRepository,
			ContaService contaService, TransferenciaRepository transferenciaRepository, Clock clock) {
		this.usuarioRepository = usuarioRepository;
		this.contaRepository = contaRepository;
		this.contaService = contaService;
		this.transferenciaRepository = transferenciaRepository;
		this.clock = clock;
	}

	/**
	 * Transfere dinheiro entre dois usuários: tranca as duas contas, confere o saldo e grava tudo ou nada.
	 *
	 * <p>Exemplo: Ana tem R$ 100 e paga R$ 100 a Beto e a Caio no mesmo instante.
	 * <pre>
	 *        pedido 1 (Beto)              pedido 2 (Caio)                    saldo da Ana no banco
	 *   1    tranca e lê o saldo: 100                                        100
	 *   2                                 tenta trancar: ESPERA              100
	 *   3    100 >= 100? sim              ...                                100
	 *   4    grava 0 e COMMIT (destranca) ...                                0
	 *   5                                 tranca e lê o saldo: 0             0
	 *   6                                 0 >= 100? não: "saldo insuficiente"
	 * </pre>
	 * O segredo é trancar ANTES de ler. Trancar depois não adianta: o saldo na memória já poderia ser velho.
	 *
	 * <p>Só as contas envolvidas ficam trancadas. Transferências entre outras pessoas correm em paralelo.
	 *
	 * <p>As outras formas de resolver e a medição de cada uma estão em {@code QuatroFormas}, nos testes.
	 */
	@Transactional
	public Comprovante transferir(PedidoDeTransferencia pedido) {
		if (pedido.payer().equals(pedido.payee())) {
			throw new RegraVioladaException("payee", "não é possível transferir para si mesmo");
		}
		Usuario pagador = usuarioRepository.findById(pedido.payer())
				.orElseThrow(() -> new RegraVioladaException("payer", "usuário não existe"));
		if (pagador.getTipo() == TipoUsuario.LOJISTA) {
			throw new RegraVioladaException("payer", "lojista só recebe transferências");
		}

		// A partir daqui, ninguém mais altera estas duas contas até o nosso COMMIT.
		List<Conta> contas = contaRepository.trancar(List.of(pedido.payer(), pedido.payee()));
		Conta origem = conta(contas, pedido.payer(), "payer");
		Conta destino = conta(contas, pedido.payee(), "payee");

		// Grava a transferência antes de mover, porque as linhas do extrato precisam do id dela.
		// Se faltar saldo, a exceção causa ROLLBACK, e esta linha some junto.
		Transferencia transferencia = transferenciaRepository.save(new Transferencia(pedido, clock.instant()));
		contaService.mover(origem, destino, transferencia.getValor(), transferencia.getId());
		return Comprovante.de(transferencia);
	}

	private static Conta conta(List<Conta> contas, Long usuarioId, String campo) {
		return contas.stream().filter(conta -> conta.getUsuarioId().equals(usuarioId)).findFirst()
				.orElseThrow(() -> new RegraVioladaException(campo, "usuário não existe"));
	}

}
