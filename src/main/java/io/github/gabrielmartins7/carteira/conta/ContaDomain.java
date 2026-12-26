package io.github.gabrielmartins7.carteira.conta;

import java.math.BigDecimal;

import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Uma linha da tabela {@code conta}: o dinheiro de um usuário. */
@Entity
// Sem o @Table, o Hibernate procuraria uma tabela com o nome da classe: "conta_domain".
@Table(name = "conta")
public class ContaDomain {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/**
	 * Só o id do dono, e não um {@code @OneToOne UsuarioDomain}. Mexer no saldo não precisa dos dados da pessoa, e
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
	protected ContaDomain() {
	}

	ContaDomain(Long usuarioId) {
		this.usuarioId = usuarioId;
		this.saldo = BigDecimal.ZERO.setScale(2); // 0.00, igual ao que o banco devolve
	}

	/**
	 * Tira dinheiro. A regra mora aqui, junto do saldo: quem usa a conta não tem como esquecer de conferir.
	 *
	 * <p>Sem {@code public}, só este pacote chama. De fora, o único caminho é o {@link ContaService}, que também
	 * escreve o extrato: assim ninguém muda um saldo sem deixar rastro.
	 */
	void debitar(BigDecimal valor) {
		if (saldo.compareTo(valor) < 0) {
			throw new RegraVioladaException("value", "saldo insuficiente");
		}
		saldo = saldo.subtract(valor);
	}

	/** Põe dinheiro. */
	void creditar(BigDecimal valor) {
		saldo = saldo.add(valor);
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
