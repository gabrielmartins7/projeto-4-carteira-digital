package io.github.gabrielmartins7.carteira.transferencia;

import static org.assertj.core.api.SoftAssertions.assertSoftly;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 200 transferências AO MESMO TEMPO. Os testes estão certos; o código é que está errado, então eles FALHAM.
 *
 * <p>Por isso ficam desligados até a etapa 4, quando o código for corrigido e esta condição sair daqui.
 * Para vê-los falhar:
 * <pre>.\mvnw.cmd test "-Dtest=TransferenciasSimultaneasTest" "-Dsimultaneas=true"</pre>
 */
@EnabledIfSystemProperty(named = "simultaneas", matches = "true",
		disabledReason = "a versão ingênua perde dinheiro; corrigida na etapa 4")
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
class TransferenciasSimultaneasTest {

	private static final int PEDIDOS = 200;

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private ContasDeTeste contasDeTeste;

	/**
	 * Cenário: Ana tem R$ 100 e tenta pagar R$ 100 a 200 pessoas ao mesmo tempo.
	 * Esperado: só uma recebe, e as outras 199 são recusadas por falta de saldo.
	 */
	@Test
	void ninguemGastaOMesmoDinheiroDuasVezes() throws Exception {
		long ana = contasDeTeste.comum("100");
		List<Long> pessoas = contasDeTeste.comuns(PEDIDOS, "0");

		int aceitas = aoMesmoTempo(pessoas.stream()
				.map(pessoa -> new PedidoDeTransferencia(new BigDecimal("100"), ana, pessoa)).toList());

		BigDecimal recebido = pessoas.stream().map(contasDeTeste::saldo).reduce(BigDecimal.ZERO, BigDecimal::add);
		assertSoftly(confere -> { // "soft" = confere tudo e mostra todas as falhas, em vez de parar na primeira
			confere.assertThat(aceitas).as("transferências aceitas").isEqualTo(1);
			confere.assertThat(recebido).as("total recebido pelas pessoas").isEqualByComparingTo("100");
			confere.assertThat(contasDeTeste.saldo(ana)).as("saldo da Ana").isEqualByComparingTo("0");
		});
	}

	/**
	 * Cenário: 200 clientes pagam R$ 1 à mesma loja ao mesmo tempo.
	 * Esperado: todos são aceitos, e a loja fica com R$ 200.
	 */
	@Test
	void aLojaRecebeTodosOsPagamentos() throws Exception {
		long loja = contasDeTeste.lojista("0");
		List<Long> clientes = contasDeTeste.comuns(PEDIDOS, "1");

		int aceitas = aoMesmoTempo(clientes.stream()
				.map(cliente -> new PedidoDeTransferencia(new BigDecimal("1"), cliente, loja)).toList());

		assertSoftly(confere -> {
			confere.assertThat(aceitas).as("transferências aceitas").isEqualTo(PEDIDOS);
			confere.assertThat(contasDeTeste.recebidas(loja)).as("transferências registradas").isEqualTo(PEDIDOS);
			confere.assertThat(contasDeTeste.saldo(loja)).as("saldo da loja").isEqualByComparingTo("200");
		});
	}

	/** Dispara todos os pedidos juntos, espera o último e devolve quantos foram aceitos. */
	private int aoMesmoTempo(List<PedidoDeTransferencia> pedidos) throws Exception {
		List<Callable<Boolean>> tarefas = new ArrayList<>();
		for (PedidoDeTransferencia pedido : pedidos) {
			tarefas.add(() -> {
				try {
					transferenciaService.transferir(pedido);
					return true;
				}
				catch (RegraVioladaException saldoInsuficiente) {
					return false; // recusa normal. Qualquer outro erro derruba o teste.
				}
			});
		}
		int aceitas = 0;
		// Threads virtuais: 200 delas custam quase nada. Só 10 por vez usam o banco, o tamanho do pool.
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
