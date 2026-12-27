package io.github.gabrielmartins7.carteira.transferencia;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.github.gabrielmartins7.carteira.autorizador.AutorizadorClient;
import io.github.gabrielmartins7.carteira.conta.ContaDomain;
import io.github.gabrielmartins7.carteira.conta.ContaRepository;
import io.github.gabrielmartins7.carteira.conta.ContaService;
import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import io.github.gabrielmartins7.carteira.outbox.OutboxService;
import io.github.gabrielmartins7.carteira.usuario.TipoUsuarioEnum;
import io.github.gabrielmartins7.carteira.usuario.UsuarioDomain;
import io.github.gabrielmartins7.carteira.usuario.UsuarioRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;

@Service
public class TransferenciaService {

	private static final Logger LOG = LoggerFactory.getLogger(TransferenciaService.class);

	private final UsuarioRepository usuarioRepository;

	private final ContaRepository contaRepository;

	private final ContaService contaService;

	private final TransferenciaRepository transferenciaRepository;

	private final AutorizadorClient autorizadorClient;

	private final TransactionTemplate transactionTemplate;

	private final OutboxService outboxService;

	private final Clock clock;

	TransferenciaService(UsuarioRepository usuarioRepository, ContaRepository contaRepository,
			ContaService contaService, TransferenciaRepository transferenciaRepository,
			AutorizadorClient autorizadorClient, TransactionTemplate transactionTemplate,
			OutboxService outboxService, Clock clock) {
		this.usuarioRepository = usuarioRepository;
		this.contaRepository = contaRepository;
		this.contaService = contaService;
		this.transferenciaRepository = transferenciaRepository;
		this.autorizadorClient = autorizadorClient;
		this.transactionTemplate = transactionTemplate;
		this.outboxService = outboxService;
		this.clock = clock;
	}

	/**
	 * Transfere dinheiro entre dois usuários, em três tempos:
	 * <pre>
	 * 1. confere o pedido         rápido, só leituras
	 * 2. pergunta ao autorizador  LENTO, até 3 segundos, sem conexão com o banco e sem conta trancada
	 * 3. move o dinheiro          rápido, numa transação
	 * </pre>
	 * Se a pergunta ficasse dentro da transação, a conta passaria esses segundos trancada, e uma das 10 conexões,
	 * ocupada. Com o autorizador lento, dez pagamentos parariam a API inteira.
	 *
	 * <p><b>Não ponha {@code @Transactional} aqui</b>, nem com {@code NEVER} ("sem transação"). Mesmo sem abrir
	 * transação, a anotação faz o Hibernate guardar a conexão da primeira leitura até o fim do método. Com 200
	 * pedidos juntos, cada um segurava uma conexão e esperava por outra para mover o dinheiro: tudo parou.
	 */
	public ResultadoDaTransferenciaDTO transferir(PedidoDeTransferenciaDTO pedido, UUID chave) {
		// Se quem chama abriu uma transação, o problema voltaria sem ninguém perceber. Melhor falhar na hora.
		Assert.state(!TransactionSynchronizationManager.isActualTransactionActive(),
				"transferir() não pode ser chamado dentro de uma transação");
		conferirPessoas(pedido);
		// Repetição de um pagamento já feito: devolve o comprovante, mesmo que o autorizador esteja fora.
		Optional<ResultadoDaTransferenciaDTO> repetida = procurarRepetida(pedido, chave);
		if (repetida.isPresent()) {
			return repetida.get();
		}
		autorizadorClient.autorizar();
		// TransactionTemplate, e não @Transactional em mover(): chamado daqui de dentro, o método não passa pelo
		// Spring, e a anotação seria ignorada em silêncio.
		ResultadoDaTransferenciaDTO resultado = transactionTemplate.execute(transacao -> mover(pedido, chave));
		if (!resultado.repetida()) {
			// Depois do COMMIT, para nunca contar uma transferência desfeita. Só o id: log não é lugar de valor nem de pessoa.
			LOG.info("Transferência {} feita", resultado.comprovante().id());
		}
		return resultado;
	}

	private void conferirPessoas(PedidoDeTransferenciaDTO pedido) {
		if (pedido.payer().equals(pedido.payee())) {
			throw new RegraVioladaException("payee", "não é possível transferir para si mesmo");
		}
		UsuarioDomain pagador = usuarioRepository.findById(pedido.payer())
				.orElseThrow(() -> new RegraVioladaException("payer", "usuário não existe"));
		if (pagador.getTipo() == TipoUsuarioEnum.LOJISTA) {
			throw new RegraVioladaException("payer", "lojista só recebe transferências");
		}
	}

	/** Vazio se a chave é nova para este pagador. */
	private Optional<ResultadoDaTransferenciaDTO> procurarRepetida(PedidoDeTransferenciaDTO pedido, UUID chave) {
		return transferenciaRepository.findByPagadorIdAndChaveIdempotencia(pedido.payer(), chave).map(anterior -> {
			if (!anterior.corresponde(pedido)) {
				// Devolver o comprovante antigo esconderia o defeito de quem chama: ele acharia que pagou o novo.
				throw new RegraVioladaException("Idempotency-Key", "chave já usada em outra transferência");
			}
			return new ResultadoDaTransferenciaDTO(ComprovanteDTO.de(anterior), true);
		});
	}

	/**
	 * Tranca as duas contas, confere o saldo e grava tudo ou nada.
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
	 * <p><b>Pedido repetido.</b> Se a chave já foi usada por este pagador, nada é movido, e a resposta é o
	 * comprovante original. A chave é gravada na mesma transação do dinheiro, então nunca existe uma sem o outro.
	 * Por isso também, um pedido recusado não gasta a chave.
	 *
	 * <p>As outras formas de resolver e a medição de cada uma estão em {@code QuatroFormas}, nos testes.
	 */
	private ResultadoDaTransferenciaDTO mover(PedidoDeTransferenciaDTO pedido, UUID chave) {
		// A partir daqui, ninguém mais altera estas duas contas até o nosso COMMIT.
		List<ContaDomain> contas = contaRepository.trancar(List.of(pedido.payer(), pedido.payee()));

		// Procura a chave DE NOVO, agora com a conta trancada. Com duas cópias do pedido juntas, as duas passaram
		// pela primeira busca com "chave nova". A segunda espera na linha de cima e, aqui, já enxerga a primeira.
		Optional<ResultadoDaTransferenciaDTO> repetida = procurarRepetida(pedido, chave);
		if (repetida.isPresent()) {
			return repetida.get();
		}

		ContaDomain origem = conta(contas, pedido.payer(), "payer");
		ContaDomain destino = conta(contas, pedido.payee(), "payee");

		// Grava a transferência antes de mover, porque as linhas do extrato precisam do id dela.
		// Se faltar saldo, a exceção causa ROLLBACK, e esta linha some junto.
		TransferenciaDomain transferencia = transferenciaRepository.save(new TransferenciaDomain(pedido, chave, clock.instant()));
		contaService.mover(origem, destino, transferencia.getValor(), transferencia.getId());
		// Na MESMA transação do dinheiro: ou ficam os dois, ou nenhum. É o que impede o aviso de se perder.
		// A carteira só conta o que aconteceu. Quem avisa a pessoa é o serviço de notificações (projeto 5).
		TransferenciaFeitaMensagemDTO mensagem = TransferenciaFeitaMensagemDTO.de(transferencia);
		outboxService.gravar(mensagem.eventoId(), TransferenciaFeitaMensagemDTO.TIPO,
				mensagem.recebedorId().toString(), mensagem);
		return new ResultadoDaTransferenciaDTO(ComprovanteDTO.de(transferencia), false);
	}

	private static ContaDomain conta(List<ContaDomain> contas, Long usuarioId, String campo) {
		return contas.stream().filter(conta -> conta.getUsuarioId().equals(usuarioId)).findFirst()
				.orElseThrow(() -> new RegraVioladaException(campo, "usuário não existe"));
	}

}
