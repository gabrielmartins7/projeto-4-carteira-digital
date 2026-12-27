package io.github.gabrielmartins7.carteira.outbox;

import java.time.Clock;
import java.util.UUID;

import io.github.gabrielmartins7.carteira.rastreio.RastreioUtils;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Guarda o que a carteira tem a contar para outros sistemas. Aqui nada é enviado: quem envia é o PublicadorService. */
@Service
public class OutboxService {

	private final EventoDeSaidaRepository eventoDeSaidaRepository;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	OutboxService(EventoDeSaidaRepository eventoDeSaidaRepository, JsonMapper jsonMapper, Clock clock) {
		this.eventoDeSaidaRepository = eventoDeSaidaRepository;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	/**
	 * Grava o evento na transação de quem chamou.
	 *
	 * <p><b>{@code MANDATORY}</b> = "exijo uma transação já aberta". O padrão ({@code REQUIRED}) abriria uma nova
	 * se não houvesse, e o evento seria gravado separado do dinheiro: o defeito que o outbox existe para evitar,
	 * de volta e em silêncio. Com {@code MANDATORY}, quem esquecer recebe um erro na hora.
	 *
	 * <p>Exemplo: {@code gravar(id, "transferencia.feita", "3", mensagem)}, com a mensagem virando JSON.
	 *
	 * @param chave de quem é o evento. Eventos com a mesma chave ficam em ordem no Kafka
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void gravar(UUID eventoId, String tipo, String chave, Object mensagem) {
		eventoDeSaidaRepository.save(new EventoDeSaidaDomain(eventoId, tipo, chave,
				jsonMapper.writeValueAsString(mensagem), RastreioUtils.atual(), clock.instant()));
	}

}
