package io.github.gabrielmartins7.carteira.usuario;

/** O que a pessoa pode fazer. Vai dentro do token, e cada sistema decide o que libera para cada papel. */
public enum PapelEnum {

	/** Usa a própria conta. */
	USUARIO,

	/** Também cuida das falhas do serviço de notificações. Aqui na carteira, não ganha nenhum acesso a mais. */
	ADMIN

}
