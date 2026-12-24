package io.github.gabrielmartins7.carteira.conta;

import java.math.BigDecimal;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

/** Uma linha da tabela {@code conta}: o dinheiro de um usuário. */
@Entity
public class Conta {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/**
	 * Só o id do dono, e não um {@code @OneToOne Usuario}. Mexer no saldo não precisa dos dados da pessoa, e
	 * assim nenhum SELECT extra em usuario aparece sem querer.
	 */
	private Long usuarioId;

	/**
	 * BigDecimal é o par do NUMERIC: valor exato. Dois cuidados:
	 * <ul>
	 * <li>{@code new BigDecimal("0.10")}, com aspas. Sem elas, o número já chega errado, como double.</li>
	 * <li>Compare com {@code compareTo}. O {@code equals} diz que 10 e 10.00 são diferentes.</li>
	 * </ul>
	 */
	private BigDecimal saldo;

	/** Exigido pelo JPA. */
	protected Conta() {
	}

	Conta(Long usuarioId) {
		this.usuarioId = usuarioId;
		this.saldo = BigDecimal.ZERO.setScale(2); // 0.00, igual ao que o banco devolve
	}

	public Long getId() {
		return id;
	}

	public Long getUsuarioId() {
		return usuarioId;
	}

	public BigDecimal getSaldo() {
		return saldo;
	}

}
