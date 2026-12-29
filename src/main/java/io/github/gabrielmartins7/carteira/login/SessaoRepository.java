package io.github.gabrielmartins7.carteira.login;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface SessaoRepository extends JpaRepository<SessaoDomain, UUID> {

	/**
	 * Busca e tranca ({@code SELECT ... FOR UPDATE}), como na transferência. Sem a trava, dois pedidos juntos com o
	 * mesmo token leriam a mesma linha, e os dois achariam que foram o primeiro.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT s FROM SessaoDomain s WHERE s.id = :id")
	Optional<SessaoDomain> trancar(UUID id);

	@Modifying
	@Query("UPDATE SessaoDomain s SET s.encerradaEm = :agora WHERE s.usuarioId = :usuarioId AND s.encerradaEm IS NULL")
	int encerrarTodas(Long usuarioId, Instant agora);

	/** As que não servem mais para nada: vencidas ou encerradas antes desta data. */
	@Modifying
	@Query("DELETE FROM SessaoDomain s WHERE s.expiraEm < :antesDe OR s.encerradaEm < :antesDe")
	int apagarAntigas(Instant antesDe);

}
