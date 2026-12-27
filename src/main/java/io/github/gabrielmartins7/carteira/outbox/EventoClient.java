package io.github.gabrielmartins7.carteira.outbox;

import java.util.List;

/**
 * Quem leva os eventos para fora. Há duas versões, e a linha {@code carteira.outbox.broker} escolhe uma:
 * <pre>
 * rabbitmq   EventoRabbitClient
 * kafka      EventoKafkaClient
 * </pre>
 * <b>Broker</b> é o nome genérico do programa que fica no meio, recebendo e entregando mensagens.
 *
 * <p>O {@link PublicadorService} só conhece esta interface. Por isso trocar de broker não mexe em nada que lida com o
 * banco, nem na transferência.
 */
interface EventoClient {

	/**
	 * Envia todos e espera as respostas. Nunca lança erro por causa do broker: o que não foi confirmado fica de fora da
	 * lista e continua pendente no banco.
	 */
	ResultadoDoEnvioDTO enviar(List<EventoDeSaidaDomain> eventos);

}
