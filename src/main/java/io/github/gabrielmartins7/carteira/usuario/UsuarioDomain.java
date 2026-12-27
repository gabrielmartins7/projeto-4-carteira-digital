package io.github.gabrielmartins7.carteira.usuario;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Uma linha da tabela {@code usuario}. Sem setters: hoje, nada muda depois do cadastro. */
@Entity
@Table(name = "usuario")
public class UsuarioDomain {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String nome;

	/** STRING grava 'COMUM'. O padrão (ORDINAL) gravaria 0, e mudar a ordem do enum trocaria todo mundo de tipo. */
	@Enumerated(EnumType.STRING)
	private TipoUsuarioEnum tipo;

	/** Todo cadastro nasce USUARIO. Não há como pedir outro pela API: veja a V7. */
	@Enumerated(EnumType.STRING)
	private PapelEnum papel = PapelEnum.USUARIO;

	private String documento;

	private String email;

	private String senhaHash;

	private Instant criadoEm;

	/** Exigido pelo JPA, que cria o objeto vazio e depois preenche. */
	protected UsuarioDomain() {
	}

	/** Recebe o hash já pronto. A senha de verdade nunca entra na entidade, então não há como gravá-la por engano. */
	UsuarioDomain(CadastroDeUsuarioDTO cadastro, String senhaHash, Instant agora) {
		this.nome = cadastro.nome();
		this.tipo = cadastro.tipo();
		this.documento = cadastro.documento();
		this.email = cadastro.email();
		this.senhaHash = senhaHash;
		this.criadoEm = agora.truncatedTo(ChronoUnit.MICROS); // a precisão que o banco guarda
	}

	public Long getId() {
		return id;
	}

	public String getNome() {
		return nome;
	}

	public TipoUsuarioEnum getTipo() {
		return tipo;
	}

	public PapelEnum getPapel() {
		return papel;
	}

	public String getDocumento() {
		return documento;
	}

	public String getEmail() {
		return email;
	}

	public String getSenhaHash() {
		return senhaHash;
	}

	public Instant getCriadoEm() {
		return criadoEm;
	}

}
