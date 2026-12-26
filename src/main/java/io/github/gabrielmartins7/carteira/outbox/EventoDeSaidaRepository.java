package io.github.gabrielmartins7.carteira.outbox;

import org.springframework.data.jpa.repository.JpaRepository;

interface EventoDeSaidaRepository extends JpaRepository<EventoDeSaidaDomain, Long> {

}
