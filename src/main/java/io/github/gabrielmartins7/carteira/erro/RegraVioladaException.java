package io.github.gabrielmartins7.carteira.erro;

/**
 * O pedido está bem escrito, mas uma regra do negócio não deixa. Vira 422.
 * Exemplo: {@code new RegraVioladaException("value", "saldo insuficiente")}.
 */
public class RegraVioladaException extends RuntimeException {

	private final String campo;

	public RegraVioladaException(String campo, String mensagem) {
		super(mensagem);
		this.campo = campo;
	}

	public String getCampo() {
		return campo;
	}

}
