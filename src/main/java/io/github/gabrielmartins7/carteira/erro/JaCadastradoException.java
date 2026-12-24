package io.github.gabrielmartins7.carteira.erro;

/** Outro usuário já usa este valor. Vira 409. Exemplo: {@code new JaCadastradoException("email")}. */
public class JaCadastradoException extends RuntimeException {

	private final String campo;

	public JaCadastradoException(String campo) {
		super(campo + " já cadastrado"); // sem o valor: a mensagem pode ir para o log, e CPF é dado pessoal
		this.campo = campo;
	}

	public String getCampo() {
		return campo;
	}

}
