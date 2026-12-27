package io.github.gabrielmartins7.carteira.outbox;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Um evento esperando para ser enviado. O porquê desta tabela está na V5. */
@Entity
@Table(name = "evento_de_saida")
public class EventoDeSaidaDomain {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private UUID eventoId;

	private String tipo;

	/** O JSON pronto. A anotação avisa o Hibernate que a coluna é JSONB; sem ela, o banco recusaria o texto. */
	@JdbcTypeCode(SqlTypes.JSON)
	private String conteudo;

	/** O número do pedido HTTP que gerou o evento. Pode ser nulo. O porquê está na V6. */
	private UUID rastreioId;

	/** De quem é o evento. No Kafka, decide a partição. O porquê está na V8. */
	private String chave;

	private Instant criadoEm;

	/** Nulo = ainda não foi enviado. */
	private Instant publicadoEm;

	/** Exigido pelo JPA. */
	protected EventoDeSaidaDomain() {
	}

	EventoDeSaidaDomain(UUID eventoId, String tipo, String chave, String conteudo, UUID rastreioId, Instant agora) {
		this.eventoId = eventoId;
		this.tipo = tipo;
		this.chave = chave;
		this.conteudo = conteudo;
		this.rastreioId = rastreioId;
		this.criadoEm = agora;
	}

	/** Só chame depois da confirmação de quem recebeu (RabbitMQ ou Kafka): marcado, este evento nunca mais é enviado. */
	void marcarPublicado(Instant quando) {
		this.publicadoEm = quando;
	}

	public Long getId() {
		return id;
	}

	public UUID getEventoId() {
		return eventoId;
	}

	public String getTipo() {
		return tipo;
	}

	public String getChave() {
		return chave;
	}

	public String getConteudo() {
		return conteudo;
	}

	public UUID getRastreioId() {
		return rastreioId;
	}

	public Instant getCriadoEm() {
		return criadoEm;
	}

	public Instant getPublicadoEm() {
		return publicadoEm;
	}

}
