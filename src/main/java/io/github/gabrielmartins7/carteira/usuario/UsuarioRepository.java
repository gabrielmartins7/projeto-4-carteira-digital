package io.github.gabrielmartins7.carteira.usuario;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

/** O Spring Data cria a implementação sozinho: save, findById, existsById... */
public interface UsuarioRepository extends JpaRepository<UsuarioDomain, Long> {

	/** Usado no login. Procure sempre em minúsculas: é assim que o e-mail é gravado. */
	Optional<UsuarioDomain> findByEmail(String email);

}
