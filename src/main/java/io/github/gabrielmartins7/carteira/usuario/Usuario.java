package io.github.gabrielmartins7.carteira.usuario;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

/** Uma linha da tabela {@code usuario}. Sem setters: hoje, nada muda depois do cadastro. */
@Entity
public class Usuario {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String nome;

	/** STRING grava 'COMUM'. O padrão (ORDINAL) gravaria 0, e mudar a ordem do enum trocaria todo mundo de tipo. */
	@Enumerated(EnumType.STRING)
	private TipoUsuario tipo;

	private String documento;

	private String email;

	private String senhaHash;

	private Instant criadoEm;

	/** Exigido pelo JPA, que cria o objeto vazio e depois preenche. */
	protected Usuario() {
	}

	/** Recebe o hash já pronto. A senha de verdade nunca entra na entidade, então não há como gravá-la por engano. */
	Usuario(CadastroDeUsuario cadastro, String senhaHash, Instant agora) {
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

	public TipoUsuario getTipo() {
		return tipo;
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
