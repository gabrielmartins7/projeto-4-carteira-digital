package io.github.gabrielmartins7.carteira.usuario;

/** O que muda entre os dois: o documento (CPF ou CNPJ) e o direito de enviar dinheiro. */
public enum TipoUsuario {

	/** Pessoa com CPF. Envia e recebe. */
	COMUM,

	/** Loja com CNPJ. Só recebe (a regra entra na transferência, na etapa 3). */
	LOJISTA

}
