package io.github.gabrielmartins7.carteira.conta;

import java.util.List;

import io.github.gabrielmartins7.carteira.erro.NaoEncontradoException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ContaService {

	private final ContaRepository contaRepository;

	ContaService(ContaRepository contaRepository) {
		this.contaRepository = contaRepository;
	}

	/**
	 * Abre a conta de um usuário novo, com saldo zero.
	 *
	 * <p>MANDATORY = exige que quem chama já tenha aberto uma transação; se não abriu, dá erro na hora. O padrão
	 * (REQUIRED) abriria uma nova em silêncio, e o usuário poderia ficar gravado sem a conta.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void abrir(Long usuarioId) {
		contaRepository.save(new Conta(usuarioId));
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
	public ContaDetalhe depositar(Long usuarioId, Deposito deposito) {
		Conta conta = contaRepository.trancar(List.of(usuarioId)).stream().findFirst()
				.orElseThrow(() -> naoEncontrado(usuarioId));
		conta.creditar(deposito.valor());
		return ContaDetalhe.de(conta);
	}

	@Transactional(readOnly = true)
	public ContaDetalhe buscarPorUsuario(Long usuarioId) {
		return ContaDetalhe.de(encontrar(usuarioId));
	}

	private Conta encontrar(Long usuarioId) {
		return contaRepository.findByUsuarioId(usuarioId).orElseThrow(() -> naoEncontrado(usuarioId));
	}

	private static NaoEncontradoException naoEncontrado(Long usuarioId) {
		return new NaoEncontradoException("Nenhum usuário com o id " + usuarioId);
	}

}
