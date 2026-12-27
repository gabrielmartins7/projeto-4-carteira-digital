package io.github.gabrielmartins7.carteira.outbox;

import java.util.List;

/**
 * Exemplo, com o broker fora do ar: {@code confirmados = []} e {@code problema = "RabbitMQ fora do ar (...)"}.
 *
 * @param confirmados só os que o broker garantiu ter guardado
 * @param problema o que deu errado com os outros, ou nulo se todos foram confirmados
 */
record ResultadoDoEnvioDTO(List<EventoDeSaidaDomain> confirmados, String problema) {
}
