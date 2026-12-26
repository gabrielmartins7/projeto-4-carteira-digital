package io.github.gabrielmartins7.carteira.usuario;

import java.time.Instant;

/**
 * O que a API devolve sobre um usuário. Nunca devolvemos a entidade direto: ela tem o hash da senha, e um
 * campo novo na tabela apareceria na API sem ninguém decidir isso.
 */
public record UsuarioDetalheDTO(Long id, TipoUsuarioEnum tipo, String nome, String documento, String email, Instant criadoEm) {

	static UsuarioDetalheDTO de(UsuarioDomain usuario) {
		return new UsuarioDetalheDTO(usuario.getId(), usuario.getTipo(), usuario.getNome(),
				DocumentoUtils.exibir(usuario.getDocumento()), usuario.getEmail(), usuario.getCriadoEm());
	}

}
