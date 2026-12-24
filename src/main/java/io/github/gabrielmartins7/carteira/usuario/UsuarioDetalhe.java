package io.github.gabrielmartins7.carteira.usuario;

import java.time.Instant;

/**
 * O que a API devolve sobre um usuário. Nunca devolvemos a entidade direto: ela tem o hash da senha, e um
 * campo novo na tabela apareceria na API sem ninguém decidir isso.
 */
public record UsuarioDetalhe(Long id, TipoUsuario tipo, String nome, String documento, String email, Instant criadoEm) {

	static UsuarioDetalhe de(Usuario usuario) {
		return new UsuarioDetalhe(usuario.getId(), usuario.getTipo(), usuario.getNome(),
				Documento.exibir(usuario.getDocumento()), usuario.getEmail(), usuario.getCriadoEm());
	}

}
