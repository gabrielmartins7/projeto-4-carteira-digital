package io.github.gabrielmartins7.carteira.usuario;

import org.springframework.data.jpa.repository.JpaRepository;

/** O Spring Data cria a implementação sozinho: save, findById, existsById... */
public interface UsuarioRepository extends JpaRepository<UsuarioDomain, Long> {
}
