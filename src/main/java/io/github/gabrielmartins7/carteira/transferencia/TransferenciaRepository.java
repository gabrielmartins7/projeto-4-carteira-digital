package io.github.gabrielmartins7.carteira.transferencia;

import org.springframework.data.jpa.repository.JpaRepository;

interface TransferenciaRepository extends JpaRepository<Transferencia, Long> {
}
