package io.github.gabrielmartins7.carteira.notificacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** O defeito que só apareceu no teste de carga: o que acontece quando a fila de avisos enche. */
@ExtendWith(OutputCaptureExtension.class)
class FilaDeAvisosTest {

	/** Cenário: 4 avisos parados, 1.000 na fila, e chega mais um. Esperado: descartado com uma linha, sem exceção. */
	@Test
	void filaCheiaDescartaSemErroGigante(CapturedOutput log) {
		ThreadPoolTaskExecutor avisosExecutor = new NotificacaoConfig().avisosExecutor();
		avisosExecutor.initialize(); // no Spring, isto é automático
		CountDownLatch liberar = new CountDownLatch(1);
		try {
			for (int i = 0; i < 1004; i++) {
				avisosExecutor.execute(() -> esperar(liberar));
			}
			assertThat(log.getAll()).doesNotContain("Fila de avisos cheia"); // até aqui, coube tudo

			assertThatCode(() -> avisosExecutor.execute(() -> { })).doesNotThrowAnyException();
			assertThat(log.getAll()).containsOnlyOnce("Fila de avisos cheia").doesNotContain("RejectedException");
		}
		finally {
			liberar.countDown();
			avisosExecutor.shutdown();
		}
	}

	private static void esperar(CountDownLatch liberar) {
		try {
			liberar.await();
		}
		catch (InterruptedException interrompida) {
			Thread.currentThread().interrupt();
		}
	}

}
