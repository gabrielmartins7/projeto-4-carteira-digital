package io.github.gabrielmartins7.carteira.transferencia;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface TransferenciaRepository extends JpaRepository<TransferenciaDomain, Long> {

	Optional<TransferenciaDomain> findByPagadorIdAndChaveIdempotencia(Long pagadorId, UUID chaveIdempotencia);

}
