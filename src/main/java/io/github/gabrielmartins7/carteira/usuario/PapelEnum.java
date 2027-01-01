package io.github.gabrielmartins7.carteira.usuario;

/** O que a pessoa pode fazer. Vai dentro do token, e cada sistema decide o que libera para cada papel. */
public enum PapelEnum {

	/** Usa a própria conta. */
	USUARIO,

	/**
	 * Também deposita, em qualquer conta, e cuida das falhas do serviço de notificações. Não vê o saldo nem o extrato de
	 * ninguém: cada permissão a mais é um estrago a mais, se o login dele for roubado.
	 */
	ADMIN

}
