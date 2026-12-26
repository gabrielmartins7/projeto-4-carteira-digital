package io.github.gabrielmartins7.carteira.notificacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.ServidorFalso;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import io.github.gabrielmartins7.carteira.transferencia.PedidoDeTransferenciaDTO;
import io.github.gabrielmartins7.carteira.transferencia.TransferenciaService;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * O serviço de avisos falha, demora e cai. A transferência não pode sentir nada disso.
 *
 * <p>As esperas são encurtadas aqui: o que importa é a ordem das coisas, e não ficar segundos olhando.
 */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest(properties = {
		"resilience4j.retry.instances.notificacao.wait-duration=20ms",
		"resilience4j.circuitbreaker.instances.notificacao.wait-duration-in-open-state=500ms"})
class NotificacaoTest {

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private NotificadorFalso notificadorFalso;

	@Autowired
	private ThreadPoolTaskExecutor avisosExecutor;

	@Autowired
	private CircuitBreakerRegistry circuitBreakerRegistry;

	@Autowired
	private ContasDeTeste contasDeTeste;

	private CircuitBreaker disjuntor;

	private long ana;

	private long beto;

	@BeforeEach
	void preparar() {
		notificadorFalso.voltarAoNormal();
		disjuntor = circuitBreakerRegistry.circuitBreaker("notificacao");
		disjuntor.reset(); // fechado e sem memória das falhas do teste anterior
		ana = contasDeTeste.comum("100");
		beto = contasDeTeste.comum("0");
	}

	@Test
	void avisaUmaVezPorTransferencia() {
		transferir("10", UUID.randomUUID());
		esperarOsAvisos();
		assertThat(notificadorFalso.chamadas).hasValue(1);
	}

	/** Cenário: falha nas duas primeiras e funciona na terceira. Esperado: insiste até conseguir, e para. */
	@Test
	void falhaPassageiraTentaDeNovo() {
		notificadorFalso.fazer(conversa ->
				ServidorFalso.responder(conversa, notificadorFalso.chamadas.get() < 3 ? 504 : 204, ""));
		transferir("10", UUID.randomUUID());
		esperarOsAvisos();
		assertThat(notificadorFalso.chamadas).hasValue(3);
	}

	/** Cenário: nunca funciona. Esperado: desiste na quarta tentativa, e o dinheiro continua transferido. */
	@Test
	void avisoPerdidoNaoDesfazATransferencia() {
		notificadorFalso.sempre(504, "");
		transferir("10", UUID.randomUUID());
		esperarOsAvisos();
		assertThat(notificadorFalso.chamadas).hasValue(4);
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("10");
	}

	/**
	 * Cenário: o aviso fica parado até o teste liberar. Esperado: a transferência responde mesmo assim.
	 * Se ela esperasse pelo aviso, nunca chegaríamos à linha que libera.
	 */
	@Test
	void quemPagaNaoEsperaOAviso() {
		CountDownLatch liberar = new CountDownLatch(1);
		notificadorFalso.fazer(conversa -> {
			try {
				liberar.await();
			}
			catch (InterruptedException interrompida) {
				Thread.currentThread().interrupt();
			}
			ServidorFalso.responder(conversa, 204, "");
		});
		long inicio = System.nanoTime();
		transferir("10", UUID.randomUUID());
		// O aviso só desistiria depois de 2 segundos, o limite de tempo dele.
		assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofMillis(1500));
		liberar.countDown();
		esperarOsAvisos();
	}

	/**
	 * Cenário: o serviço cai de vez. Esperado: depois de 10 falhas o disjuntor abre, e as transferências seguintes
	 * nem tentam avisar. Quando o serviço volta, o disjuntor testa e fecha sozinho.
	 */
	@Test
	void disjuntorAbreEFechaSozinho() {
		notificadorFalso.sempre(504, "");
		for (int i = 0; i < 8; i++) { // 8 avisos x 4 tentativas = 32 chamadas, se não houvesse disjuntor
			transferir("1", UUID.randomUUID());
			esperarOsAvisos();
		}
		assertThat(notificadorFalso.chamadas).hasValue(10);
		assertThat(disjuntor.getState()).isEqualTo(CircuitBreaker.State.OPEN);
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("8"); // o dinheiro nunca parou

		notificadorFalso.voltarAoNormal();
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			transferir("1", UUID.randomUUID());
			esperarOsAvisos();
			assertThat(disjuntor.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
		});
	}

	/** Cenário: um pedido recusado e um repetido. Esperado: nenhum aviso novo, porque nenhum dinheiro se moveu. */
	@Test
	void soAvisaQuandoODinheiroSeMove() {
		assertThatThrownBy(() -> transferir("100.01", UUID.randomUUID())).isInstanceOf(RegraVioladaException.class);
		esperarOsAvisos();
		assertThat(notificadorFalso.chamadas).hasValue(0);

		UUID chave = UUID.randomUUID();
		transferir("10", chave);
		transferir("10", chave);
		esperarOsAvisos();
		assertThat(notificadorFalso.chamadas).hasValue(1);
	}

	private void transferir(String valor, UUID chave) {
		transferenciaService.transferir(new PedidoDeTransferenciaDTO(new BigDecimal(valor), ana, beto), chave);
	}

	/** O aviso entra na fila antes de transferir() voltar; então, fila vazia e ninguém trabalhando = acabou. */
	private void esperarOsAvisos() {
		await().pollInterval(Duration.ofMillis(10)).atMost(Duration.ofSeconds(15)).until(() ->
				avisosExecutor.getThreadPoolExecutor().getCompletedTaskCount()
						== avisosExecutor.getThreadPoolExecutor().getTaskCount());
	}

}
