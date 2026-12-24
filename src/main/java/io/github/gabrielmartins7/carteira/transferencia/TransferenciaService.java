package io.github.gabrielmartins7.carteira.transferencia;

import java.time.Clock;

import io.github.gabrielmartins7.carteira.conta.Conta;
import io.github.gabrielmartins7.carteira.conta.ContaRepository;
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

	private final TransferenciaRepository transferenciaRepository;

	private final Clock clock;

	TransferenciaService(UsuarioRepository usuarioRepository, ContaRepository contaRepository,
			TransferenciaRepository transferenciaRepository, Clock clock) {
		this.usuarioRepository = usuarioRepository;
		this.contaRepository = contaRepository;
		this.transferenciaRepository = transferenciaRepository;
		this.clock = clock;
	}

	/**
	 * Transfere dinheiro entre dois usuários.
	 *
	 * <p><b>!!! VERSÃO INGÊNUA, COM DEFEITO DE PROPÓSITO !!!</b> Será corrigida na etapa 4.
	 *
	 * <p>Parece certa: tem {@code @Transactional}, confere o saldo e grava tudo ou nada. Com um pedido por vez,
	 * funciona. O defeito aparece com dois pedidos juntos. Ana tem R$ 100 e paga R$ 100 a Beto e a Caio:
	 * <pre>
	 *        pedido 1 (Beto)             pedido 2 (Caio)            saldo da Ana no banco
	 *   1    lê o saldo: 100                                        100
	 *   2                                lê o saldo: 100            100   (o pedido 1 ainda não deu COMMIT)
	 *   3    100 >= 100? sim             100 >= 100? sim            100
	 *   4    grava saldo = 0 e COMMIT                               0     (Beto recebeu 100)
	 *   5                                grava saldo = 0 e COMMIT   0     (Caio recebeu 100)
	 * </pre>
	 * Ana tinha 100, e saíram 200. O nome disso é <b>lost update</b> (atualização perdida): o pedido 2 decidiu
	 * com um saldo velho e gravou por cima do pedido 1.
	 *
	 * <p>O CHECK (saldo >= 0) do banco não pega, porque o saldo gravado foi 0, e nunca negativo.
	 * O {@code @Transactional} garante o "ou tudo, ou nada" de CADA pedido. Ele não põe os pedidos em fila.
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

		// PASSO 1: lê os dois saldos para a memória do Java. A partir daqui, eles podem estar velhos.
		Conta origem = conta(pedido.payer(), "payer");
		Conta destino = conta(pedido.payee(), "payee");

		// PASSO 2: decide e calcula com os valores lidos.
		origem.debitar(pedido.value());
		destino.creditar(pedido.value());

		// PASSO 3: no commit, o Hibernate grava o RESULTADO: UPDATE conta SET saldo = 0 WHERE id = 1.
		// Repare que não é "saldo = saldo - 100". Ele escreve por cima do que estiver lá.
		return Comprovante.de(transferenciaRepository.save(new Transferencia(pedido, clock.instant())));
	}

	private Conta conta(Long usuarioId, String campo) {
		return contaRepository.findByUsuarioId(usuarioId)
				.orElseThrow(() -> new RegraVioladaException(campo, "usuário não existe"));
	}

}
