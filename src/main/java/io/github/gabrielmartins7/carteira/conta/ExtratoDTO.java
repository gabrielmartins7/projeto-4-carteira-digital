package io.github.gabrielmartins7.carteira.conta;

import java.util.List;

/**
 * Uma página do extrato.
 *
 * @param proximo passe em {@code ?antesDe=} para ver as linhas mais antigas; nulo quando não há mais
 */
public record ExtratoDTO(List<ItemDoExtratoDTO> lancamentos, Long proximo) {

	/** Recebe uma linha a MAIS que o tamanho pedido: se ela veio, existe outra página. Evita um count(*). */
	static ExtratoDTO de(List<ItemDoExtratoDTO> linhas, int tamanho) {
		if (linhas.size() <= tamanho) {
			return new ExtratoDTO(linhas, null);
		}
		List<ItemDoExtratoDTO> pagina = linhas.subList(0, tamanho);
		return new ExtratoDTO(pagina, pagina.getLast().id());
	}

}
