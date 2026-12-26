package io.github.gabrielmartins7.carteira.conta;

/** Por que o saldo mudou. */
public enum TipoLancamentoEnum {

	/** O que a conta já tinha quando o extrato passou a existir. Só a migração V3 cria. */
	SALDO_INICIAL,

	DEPOSITO,

	/** Saiu para outra pessoa: valor negativo. */
	TRANSFERENCIA_ENVIADA,

	/** Entrou de outra pessoa: valor positivo. */
	TRANSFERENCIA_RECEBIDA

}
