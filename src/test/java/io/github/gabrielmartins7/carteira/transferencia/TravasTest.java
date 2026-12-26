package io.github.gabrielmartins7.carteira.transferencia;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import io.github.gabrielmartins7.carteira.AoMesmoTempo;
import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.Logado;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** O lado ruim das travas: o que acontece quando elas se cruzam ou demoram demais. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
@AutoConfigureMockMvc
class TravasTest {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private ContasDeTeste contasDeTeste;

	@Autowired
	private MockMvc mockMvc;

	/**
	 * Provoca um DEADLOCK: duas transações trancam as mesmas contas em ordem trocada.
	 * <pre>
	 * transação 1: tranca Ana  ... quer Beto
	 * transação 2: tranca Beto ... quer Ana
	 * </pre>
	 * Esperado: depois de 1 segundo ({@code deadlock_timeout}), o PostgreSQL percebe o círculo e cancela uma
	 * das duas, com o código 40P01. A outra segue e termina.
	 */
	@Test
	void trancarEmOrdemTrocadaCausaDeadlock() throws Exception {
		long ana = contasDeTeste.comum("100");
		long beto = contasDeTeste.comum("100");
		CyclicBarrier ambasTrancaramAPrimeira = new CyclicBarrier(2);
		AtomicReference<String> codigoDoErro = new AtomicReference<>();

		int terminaram = AoMesmoTempo.contarAceitas(List.of(
				trancarDuas(ana, beto, ambasTrancaramAPrimeira, codigoDoErro),
				trancarDuas(beto, ana, ambasTrancaramAPrimeira, codigoDoErro)));

		assertThat(terminaram).isEqualTo(1);
		assertThat(codigoDoErro.get()).isEqualTo("40P01"); // deadlock_detected
	}

	/**
	 * Cenário: outra transação tranca a conta da Ana e não termina. Chega uma transferência da Ana.
	 * Esperado: ela espera 5 segundos ({@code lock_timeout}) e responde 503, sem mexer em nenhum saldo.
	 */
	@Test
	void contaOcupadaPorMuitoTempoResponde503() throws Exception {
		long ana = contasDeTeste.comum("100");
		long beto = contasDeTeste.comum("0");

		transactionTemplate.executeWithoutResult(transacaoEsquecidaAberta -> {
			trancar(ana);
			try {
				// Em outra thread: na mesma, o pedido entraria nesta transação e não esperaria por si próprio.
				AoMesmoTempo.contarAceitas(List.of(() -> {
					mockMvc.perform(post("/transfer").with(Logado.como(ana)).header("Idempotency-Key", UUID.randomUUID())
							.contentType(MediaType.APPLICATION_JSON).content("""
							{ "value": 10, "payer": %d, "payee": %d }""".formatted(ana, beto)))
							.andExpect(status().isServiceUnavailable())
							.andExpect(header().string("Retry-After", "1"))
							.andExpect(jsonPath("$.detail").value(
									"Conta ocupada por outra operação. Nada foi alterado; tente de novo"));
					return true;
				}));
			}
			catch (Exception erro) {
				throw new IllegalStateException(erro);
			}
		});

		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
		assertThat(contasDeTeste.saldo(beto)).isZero();
		assertThat(contasDeTeste.recebidas(beto)).isZero();
	}

	/** Devolve true se conseguiu trancar as duas, e false se o banco cancelou esta transação. */
	private Callable<Boolean> trancarDuas(long primeira, long segunda, CyclicBarrier barreira,
			AtomicReference<String> codigoDoErro) {
		return () -> {
			try {
				return transactionTemplate.execute(transacao -> {
					trancar(primeira);
					esperarAOutra(barreira); // garante o cruzamento, em vez de depender da sorte
					trancar(segunda);
					return true;
				});
			}
			catch (PessimisticLockingFailureException cancelada) {
				codigoDoErro.set(((SQLException) cancelada.getMostSpecificCause()).getSQLState());
				return false;
			}
		};
	}

	private void trancar(long usuario) {
		jdbcTemplate.queryForList("SELECT id FROM conta WHERE usuario_id = ? FOR UPDATE", usuario);
	}

	private static void esperarAOutra(CyclicBarrier barreira) {
		try {
			barreira.await(5, TimeUnit.SECONDS);
		}
		catch (Exception erro) {
			throw new IllegalStateException(erro);
		}
	}

}
