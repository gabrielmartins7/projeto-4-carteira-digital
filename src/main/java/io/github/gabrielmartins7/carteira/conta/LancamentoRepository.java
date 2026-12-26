package io.github.gabrielmartins7.carteira.conta;

import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * Estende {@code Repository}, que vem vazio, e não {@code JpaRepository}, que traria {@code delete} e
 * companhia. O que não pode ser feito nem aparece no autocompletar.
 */
interface LancamentoRepository extends Repository<LancamentoDomain, Long> {

	LancamentoDomain save(LancamentoDomain lancamento);

	/**
	 * Uma página do extrato, da linha mais nova para a mais velha.
	 *
	 * <p>Pagina por CURSOR, como a rolagem do projeto 3: "as próximas 20 com id menor que 57". Com número de
	 * página, uma transferência que chegasse no meio da leitura empurraria tudo, e uma linha apareceria repetida.
	 *
	 * <p>O CASE acha a OUTRA pessoa: se saiu dinheiro, é quem recebeu; se entrou, é quem pagou. LEFT JOIN,
	 * porque o depósito não tem outra pessoa, e com o JOIN comum ele sumiria do extrato.
	 */
	@Query("""
			SELECT new io.github.gabrielmartins7.carteira.conta.ItemDoExtratoDTO(
			           l.id, l.tipo, l.valor, l.saldoDepois, u.nome, l.criadoEm)
			FROM LancamentoDomain l
			LEFT JOIN TransferenciaDomain t ON t.id = l.transferenciaId
			LEFT JOIN UsuarioDomain u ON u.id = CASE WHEN l.valor < 0 THEN t.recebedorId ELSE t.pagadorId END
			WHERE l.contaId = :contaId AND l.id < :antesDe
			ORDER BY l.id DESC""")
	List<ItemDoExtratoDTO> extrato(Long contaId, long antesDe, Limit limite);

}
