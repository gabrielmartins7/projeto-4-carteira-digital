package io.github.gabrielmartins7.carteira.transferencia;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;

import io.github.gabrielmartins7.carteira.AoMesmoTempo;
import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.transferencia.QuatroFormas.Forma;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Passa as quatro formas pelos mesmos cenários que derrubaram a versão ingênua, e mede o tempo de cada uma. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
class QuatroFormasTest {

	private static final int PEDIDOS = 200;

	private static final BigDecimal UM_REAL = new BigDecimal("1");

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private ContasDeTeste contasDeTeste;

	private QuatroFormas quatroFormas;

	@BeforeEach
	void preparar() {
		// Só a forma VERSAO usa esta coluna. Ela existe apenas no banco descartável dos testes.
		jdbcTemplate.execute("ALTER TABLE conta ADD COLUMN IF NOT EXISTS versao BIGINT NOT NULL DEFAULT 0");
		quatroFormas = new QuatroFormas(jdbcTemplate, transactionManager);
	}

	/** Cenário: R$ 100 e 200 pagamentos de R$ 100. Esperado, nas quatro: um só é aceito. */
	@ParameterizedTest
	@EnumSource
	void ninguemGastaOMesmoDinheiroDuasVezes(Forma forma) throws Exception {
		long ana = contasDeTeste.comum("100");
		List<Long> pessoas = contasDeTeste.comuns(PEDIDOS, "0");

		int aceitas = AoMesmoTempo.contarAceitas(pessoas.stream()
				.<Callable<Boolean>>map(pessoa -> () -> quatroFormas.transferir(forma, ana, pessoa, new BigDecimal("100")))
				.toList());

		assertThat(aceitas).isEqualTo(1);
		assertThat(contasDeTeste.saldo(ana)).isZero();
		assertThat(pessoas.stream().map(contasDeTeste::saldo).reduce(BigDecimal.ZERO, BigDecimal::add))
				.isEqualByComparingTo("100");
	}

	/** Cenário: 200 clientes pagam R$ 1 à mesma loja. Esperado, nas quatro: a loja fica com R$ 200. */
	@ParameterizedTest
	@EnumSource
	void aLojaRecebeTodosOsPagamentos(Forma forma) throws Exception {
		mesmaLoja(forma);
	}

	/**
	 * A medição. Demora, e tempo muda de máquina para máquina; por isso não roda com os outros testes:
	 * <pre>.\mvnw.cmd test "-Dtest=QuatroFormasTest#medir" "-Dmedir=true"</pre>
	 */
	@Test
	@EnabledIfSystemProperty(named = "medir", matches = "true", disabledReason = "medição, rode com -Dmedir=true")
	void medir() throws Exception {
		System.out.printf("%n%-16s %-14s %12s %12s%n", "FORMA", "CENARIO", "MEDIANA (ms)", "REPETICOES");
		for (boolean disputa : new boolean[] {true, false}) {
			medirCenario(disputa);
		}
	}

	private void medirCenario(boolean disputa) throws Exception {
		int rodadas = 7;
		long[][] tempos = new long[Forma.values().length][rodadas];
		int[][] repeticoes = new int[Forma.values().length][rodadas];
		for (int rodada = -2; rodada < rodadas; rodada++) { // as 2 primeiras são aquecimento da JVM, sem contar
			List<Forma> ordem = new ArrayList<>(List.of(Forma.values()));
			Collections.rotate(ordem, rodada); // muda quem começa, para nenhuma ser favorecida
			for (Forma forma : ordem) {
				quatroFormas.repeticoes.set(0);
				long ms = disputa ? mesmaLoja(forma) : contasDiferentes(forma);
				if (rodada >= 0) {
					tempos[forma.ordinal()][rodada] = ms;
					repeticoes[forma.ordinal()][rodada] = quatroFormas.repeticoes.get();
				}
			}
		}
		for (Forma forma : Forma.values()) {
			Arrays.sort(tempos[forma.ordinal()]);
			Arrays.sort(repeticoes[forma.ordinal()]);
			System.out.printf("%-16s %-14s %12d %12d   (de %d a %d ms)%n", forma, disputa ? "mesma loja" : "sem disputa",
					tempos[forma.ordinal()][rodadas / 2], repeticoes[forma.ordinal()][rodadas / 2],
					tempos[forma.ordinal()][0], tempos[forma.ordinal()][rodadas - 1]);
		}
	}

	private long mesmaLoja(Forma forma) throws Exception {
		long loja = contasDeTeste.lojista("0");
		List<Long> lojas = Collections.nCopies(PEDIDOS, loja);
		long ms = pagarUmReal(forma, lojas);
		assertThat(contasDeTeste.recebidas(loja)).isEqualTo(PEDIDOS);
		assertThat(contasDeTeste.saldo(loja)).isEqualByComparingTo("200");
		return ms;
	}

	private long contasDiferentes(Forma forma) throws Exception {
		return pagarUmReal(forma, contasDeTeste.comuns(PEDIDOS, "0"));
	}

	/** Cada recebedor recebe R$ 1 de um cliente só dele. Devolve quantos milissegundos levou. */
	private long pagarUmReal(Forma forma, List<Long> recebedores) throws Exception {
		List<Long> clientes = contasDeTeste.comuns(PEDIDOS, "1");
		List<Callable<Boolean>> tarefas = IntStream.range(0, PEDIDOS)
				.<Callable<Boolean>>mapToObj(
						i -> () -> quatroFormas.transferir(forma, clientes.get(i), recebedores.get(i), UM_REAL))
				.toList();
		long inicio = System.nanoTime();
		assertThat(AoMesmoTempo.contarAceitas(tarefas)).isEqualTo(PEDIDOS);
		return (System.nanoTime() - inicio) / 1_000_000;
	}

}
