package io.github.gabrielmartins7.carteira.conta;

import java.util.List;

/**
 * Uma página do extrato.
 *
 * @param proximo passe em {@code ?antesDe=} para ver as linhas mais antigas; nulo quando não há mais
 */
public record Extrato(List<ItemDoExtrato> lancamentos, Long proximo) {

	/** Recebe uma linha a MAIS que o tamanho pedido: se ela veio, existe outra página. Evita um count(*). */
	static Extrato de(List<ItemDoExtrato> linhas, int tamanho) {
		if (linhas.size() <= tamanho) {
			return new Extrato(linhas, null);
		}
		List<ItemDoExtrato> pagina = linhas.subList(0, tamanho);
		return new Extrato(pagina, pagina.getLast().id());
	}

}
