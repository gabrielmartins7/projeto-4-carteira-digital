package io.github.gabrielmartins7.carteira.transferencia;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import io.github.gabrielmartins7.carteira.AoMesmoTempo;
import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.conta.ContaService;
import io.github.gabrielmartins7.carteira.conta.DepositoDTO;
import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 200 operações AO MESMO TEMPO, no código de verdade. São os testes que a versão ingênua da etapa 3 reprovava:
 * R$ 100 viravam R$ 1.000, e uma loja que devia ter R$ 200 ficava com uns R$ 30.
 */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
class TransferenciasSimultaneasTest {

	private static final int PEDIDOS = 200;

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private ContaService contaService;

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
				.map(pessoa -> new PedidoDeTransferenciaDTO(new BigDecimal("100"), ana, pessoa)).toList());

		BigDecimal recebido = pessoas.stream().map(contasDeTeste::saldo).reduce(BigDecimal.ZERO, BigDecimal::add);
		assertSoftly(confere -> { // "soft" = confere tudo e mostra todas as falhas, em vez de parar na primeira
			confere.assertThat(aceitas).as("transferências aceitas").isEqualTo(1);
			confere.assertThat(recebido).as("total recebido pelas pessoas").isEqualByComparingTo("100");
			confere.assertThat(contasDeTeste.saldo(ana)).as("saldo da Ana").isEqualByComparingTo("0");
			confere.assertThat(contasDeTeste.divergencias(ana)).as("extrato da Ana").isEmpty();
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
				.map(cliente -> new PedidoDeTransferenciaDTO(new BigDecimal("1"), cliente, loja)).toList());

		assertSoftly(confere -> {
			confere.assertThat(aceitas).as("transferências aceitas").isEqualTo(PEDIDOS);
			confere.assertThat(contasDeTeste.recebidas(loja)).as("transferências registradas").isEqualTo(PEDIDOS);
			confere.assertThat(contasDeTeste.saldo(loja)).as("saldo da loja").isEqualByComparingTo("200");
			confere.assertThat(contasDeTeste.divergencias(loja)).as("extrato da loja").isEmpty();
		});
	}

	/**
	 * Cenário: Ana e Beto pagam R$ 1 um ao outro, 100 vezes cada, tudo ao mesmo tempo.
	 * Esperado: os 200 são aceitos, sem deadlock, e cada um termina com o que tinha.
	 */
	@Test
	void pagamentosCruzadosNaoSeTravam() throws Exception {
		long ana = contasDeTeste.comum("100");
		long beto = contasDeTeste.comum("100");
		List<PedidoDeTransferenciaDTO> pedidos = new ArrayList<>();
		for (int i = 0; i < PEDIDOS / 2; i++) {
			pedidos.add(new PedidoDeTransferenciaDTO(new BigDecimal("1"), ana, beto));
			pedidos.add(new PedidoDeTransferenciaDTO(new BigDecimal("1"), beto, ana));
		}

		assertThat(aoMesmoTempo(pedidos)).isEqualTo(PEDIDOS);
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("100");
		assertThat(contasDeTeste.divergencias(ana, beto)).isEmpty();
	}

	/** Cenário: 200 depósitos de R$ 1 na mesma conta ao mesmo tempo. Esperado: saldo de R$ 200. */
	@Test
	void nenhumDepositoSePerde() throws Exception {
		long ana = contasDeTeste.comum("0");
		Callable<Boolean> deposito = () -> {
			contaService.depositar(ana, new DepositoDTO(new BigDecimal("1")));
			return true;
		};
		AoMesmoTempo.contarAceitas(Collections.nCopies(PEDIDOS, deposito));
		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("200");
		assertThat(contasDeTeste.divergencias(ana)).isEmpty();
	}

	/** Dispara todos os pedidos juntos e devolve quantos foram aceitos. */
	private int aoMesmoTempo(List<PedidoDeTransferenciaDTO> pedidos) throws Exception {
		return AoMesmoTempo.contarAceitas(pedidos.stream().<Callable<Boolean>>map(pedido -> () -> {
			try {
				transferenciaService.transferir(pedido, UUID.randomUUID()); // chave nova: outro pagamento
				return true;
			}
			catch (RegraVioladaException saldoInsuficiente) {
				return false; // recusa normal. Qualquer outro erro derruba o teste.
			}
		}).toList());
	}

}
