package io.github.gabrielmartins7.carteira.conta;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

import io.github.gabrielmartins7.carteira.erro.NaoEncontradoException;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ContaService {

	private final ContaRepository contaRepository;

	private final LancamentoRepository lancamentoRepository;

	private final Clock clock;

	ContaService(ContaRepository contaRepository, LancamentoRepository lancamentoRepository, Clock clock) {
		this.contaRepository = contaRepository;
		this.lancamentoRepository = lancamentoRepository;
		this.clock = clock;
	}

	/**
	 * Abre a conta de um usuário novo, com saldo zero.
	 *
	 * <p>MANDATORY = exige que quem chama já tenha aberto uma transação; se não abriu, dá erro na hora. O padrão
	 * (REQUIRED) abriria uma nova em silêncio, e o usuário poderia ficar gravado sem a conta.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void abrir(Long usuarioId) {
		contaRepository.save(new ContaDomain(usuarioId));
	}

	/**
	 * Põe dinheiro na conta. Num sistema real, isto viria de um Pix ou boleto confirmado.
	 *
	 * <p>Não há nenhum {@code save}: a conta foi lida dentro da transação, então o Hibernate está de olho nela
	 * e envia o UPDATE sozinho no commit.
	 *
	 * <p>Tranca a conta antes de ler, pelo mesmo motivo da transferência: dois depósitos juntos leriam o mesmo
	 * saldo, e um apagaria o outro.
	 */
	@Transactional
	public ContaDetalheDTO depositar(Long usuarioId, DepositoDTO deposito) {
		ContaDomain conta = contaRepository.trancar(List.of(usuarioId)).stream().findFirst()
				.orElseThrow(() -> naoEncontrado(usuarioId));
		creditar(conta, TipoLancamentoEnum.DEPOSITO, deposito.valor(), null);
		return ContaDetalheDTO.de(conta);
	}

	/**
	 * Move dinheiro entre duas contas e escreve as duas linhas do extrato. Exemplo com R$ 30:
	 * <pre>
	 * Ana   TRANSFERENCIA_ENVIADA   -30.00
	 * Beto  TRANSFERENCIA_RECEBIDA  +30.00     soma = 0
	 * </pre>
	 * As contas precisam vir de {@link ContaRepository#trancar}. MANDATORY: só dentro da transação de quem
	 * chamou, para saldos, extrato e transferência valerem juntos ou não valerem.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void mover(ContaDomain origem, ContaDomain destino, BigDecimal valor, Long transferenciaId) {
		origem.debitar(valor); // sem saldo, a exceção sai daqui e desfaz a transação inteira
		registrar(origem, TipoLancamentoEnum.TRANSFERENCIA_ENVIADA, valor.negate(), transferenciaId);
		creditar(destino, TipoLancamentoEnum.TRANSFERENCIA_RECEBIDA, valor, transferenciaId);
	}

	/** Uma página do extrato, da linha mais nova para a mais velha. */
	@Transactional(readOnly = true)
	public ExtratoDTO extrato(Long usuarioId, long antesDe, int tamanho) {
		ContaDomain conta = encontrar(usuarioId); // usuário inexistente dá 404, e não um extrato vazio
		return ExtratoDTO.de(lancamentoRepository.extrato(conta.getId(), antesDe, Limit.of(tamanho + 1)), tamanho);
	}

	private void creditar(ContaDomain conta, TipoLancamentoEnum tipo, BigDecimal valor, Long transferenciaId) {
		conta.creditar(valor);
		registrar(conta, tipo, valor, transferenciaId);
	}

	private void registrar(ContaDomain conta, TipoLancamentoEnum tipo, BigDecimal valor, Long transferenciaId) {
		lancamentoRepository.save(new LancamentoDomain(conta, tipo, valor, transferenciaId, clock.instant()));
	}

	@Transactional(readOnly = true)
	public ContaDetalheDTO buscarPorUsuario(Long usuarioId) {
		return ContaDetalheDTO.de(encontrar(usuarioId));
	}

	private ContaDomain encontrar(Long usuarioId) {
		return contaRepository.findByUsuarioId(usuarioId).orElseThrow(() -> naoEncontrado(usuarioId));
	}

	private static NaoEncontradoException naoEncontrado(Long usuarioId) {
		return new NaoEncontradoException("Nenhum usuário com o id " + usuarioId);
	}

}
