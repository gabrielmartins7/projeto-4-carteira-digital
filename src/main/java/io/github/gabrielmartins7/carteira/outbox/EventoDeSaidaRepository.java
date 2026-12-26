package io.github.gabrielmartins7.carteira.outbox;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface EventoDeSaidaRepository extends JpaRepository<EventoDeSaidaDomain, Long> {

	/**
	 * Os pendentes mais antigos, trancados até o fim da transação.
	 *
	 * <p><b>{@code SKIP LOCKED}</b> = "pule os que já estão trancados". Com duas cópias da API no ar:
	 * <pre>
	 * cópia 1   tranca os eventos 1 a 100
	 * cópia 2   só FOR UPDATE: espera a cópia 1 terminar      com SKIP LOCKED: pega do 101 ao 200, na hora
	 * </pre>
	 * Sem o FOR UPDATE, as duas pegariam os mesmos 100, e cada evento sairia duas vezes.
	 *
	 * <p>O preço: com mais de uma cópia, o evento 101 pode chegar antes do 1. Para avisos, não faz diferença.
	 */
	@Query(nativeQuery = true, value = """
			SELECT * FROM evento_de_saida
			WHERE publicado_em IS NULL
			ORDER BY id
			LIMIT :quantos
			FOR UPDATE SKIP LOCKED""")
	List<EventoDeSaidaDomain> trancarPendentes(int quantos);

	/** Pendente tem publicado_em nulo, e nulo nunca é "menor que" uma data: ele não entra aqui. */
	@Modifying
	@Query("DELETE FROM EventoDeSaidaDomain e WHERE e.publicadoEm < :antesDe")
	int apagarPublicadosAntesDe(Instant antesDe);

}
