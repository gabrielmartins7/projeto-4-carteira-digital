package io.github.gabrielmartins7.carteira;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Dispara várias tarefas juntas, como se fossem pessoas usando o sistema no mesmo instante. */
public final class AoMesmoTempo {

	private AoMesmoTempo() {
	}

	/**
	 * Espera todas terminarem e devolve quantas responderam {@code true}. Se uma lançar erro, o teste cai.
	 *
	 * <p>Threads virtuais: 200 delas custam quase nada. Só 10 por vez usam o banco, o tamanho do pool.
	 */
	public static int contarAceitas(List<Callable<Boolean>> tarefas) throws Exception {
		int aceitas = 0;
		try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
			for (Future<Boolean> resposta : executor.invokeAll(tarefas)) {
				if (resposta.get()) {
					aceitas++;
				}
			}
		}
		return aceitas;
	}

}
