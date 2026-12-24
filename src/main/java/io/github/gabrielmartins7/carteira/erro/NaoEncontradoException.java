package io.github.gabrielmartins7.carteira.erro;

/** O recurso pedido não existe. Vira 404. A mensagem vai para o usuário. */
public class NaoEncontradoException extends RuntimeException {

	public NaoEncontradoException(String mensagem) {
		super(mensagem);
	}

}
