package io.github.gabrielmartins7.carteira.conta;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ContaRepository extends JpaRepository<Conta, Long> {

	/** O Spring Data lê o nome do método e monta: {@code SELECT ... FROM conta WHERE usuario_id = ?}. */
	Optional<Conta> findByUsuarioId(Long usuarioId);

}
