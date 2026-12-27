package io.github.gabrielmartins7.carteira.rastreio;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Dá um número a cada pedido, como o código de rastreio de uma encomenda.
 *
 * <p>Um filtro roda antes e depois de todo pedido HTTP. Este é o primeiro da fila ({@code HIGHEST_PRECEDENCE}): assim
 * até um 401, que nem chega ao controller, tem o seu número.
 *
 * <p>Exemplo: a mesma busca acha a história inteira, nos logs dos DOIS serviços:
 * <pre>
 * carteira      [f3a1...] Transferência 42 feita
 * notificações  [f3a1...] Transferência 42 recebida da fila
 * notificações  [f3a1...] Aviso da transferência 42 enviado
 * </pre>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RastreioFilter extends OncePerRequestFilter {

	/** Quem reclama de um erro informa este número, e a investigação começa por ele. */
	static final String HEADER = "X-Rastreio-Id";

	/**
	 * <b>MDC</b>: um bloco de notas que pertence à thread. O que está nele, o log escreve sozinho em cada linha, sem
	 * mudar nenhum {@code LOG.info}. Quem o imprime é o {@code logging.pattern.correlation}.
	 *
	 * <p>O número é sempre criado aqui, e não lido do pedido. Aceitar o que vem de fora deixaria qualquer um escolher
	 * o que aparece no nosso log, ou repetir o número de outra pessoa para confundir a investigação.
	 */
	@Override
	protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain proximos)
			throws ServletException, IOException {
		String rastreioId = UUID.randomUUID().toString();
		MDC.put(RastreioUtils.CHAVE, rastreioId);
		resposta.setHeader(HEADER, rastreioId);
		try {
			proximos.doFilter(pedido, resposta);
		}
		finally {
			MDC.remove(RastreioUtils.CHAVE); // a thread atende outro pedido depois deste, e levaria o número errado
		}
	}

}
