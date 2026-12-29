package io.github.gabrielmartins7.carteira.login;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Uma linha da tabela {@code sessao}: uma pessoa em um aparelho. */
@Entity
@Table(name = "sessao")
public class SessaoDomain {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	private Long usuarioId;

	/** O hash do único token que vale agora. CHAR no banco, porque o tamanho é sempre 64. */
	@JdbcTypeCode(SqlTypes.CHAR)
	private String tokenHash;

	@JdbcTypeCode(SqlTypes.CHAR)
	private String tokenAnteriorHash;

	private Instant criadaEm;

	private Instant renovadaEm;

	private Instant expiraEm;

	private Instant encerradaEm;

	/** Exigido pelo JPA. */
	protected SessaoDomain() {
	}

	SessaoDomain(Long usuarioId, String tokenHash, Instant agora, Duration validade) {
		this.usuarioId = usuarioId;
		this.tokenHash = tokenHash;
		this.criadaEm = agora;
		this.renovadaEm = agora;
		this.expiraEm = agora.plus(validade);
	}

	boolean aberta(Instant agora) {
		return encerradaEm == null && agora.isBefore(expiraEm);
	}

	/** O token novo passa a valer, e o prazo recomeça: quem usa o app toda semana não precisa entrar de novo. */
	void renovar(String novoHash, Instant agora, Duration validade) {
		this.tokenAnteriorHash = this.tokenHash;
		this.tokenHash = novoHash;
		this.renovadaEm = agora;
		this.expiraEm = agora.plus(validade);
	}

	/**
	 * A resposta da renovação se perdeu no caminho, e o aplicativo pediu de novo. Só o token muda: a hora da renovação
	 * fica como estava, senão bastaria repetir sem parar para esticar a tolerância para sempre.
	 */
	void repetirRenovacao(String novoHash) {
		this.tokenHash = novoHash;
	}

	void encerrar(Instant agora) {
		if (encerradaEm == null) {
			this.encerradaEm = agora;
		}
	}

	UUID getId() {
		return id;
	}

	Long getUsuarioId() {
		return usuarioId;
	}

	String getTokenHash() {
		return tokenHash;
	}

	String getTokenAnteriorHash() {
		return tokenAnteriorHash;
	}

	Instant getRenovadaEm() {
		return renovadaEm;
	}

}
