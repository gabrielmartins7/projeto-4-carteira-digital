package io.github.gabrielmartins7.carteira.conta;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Uma linha do extrato. Só nasce: não tem nenhum método que altere, e o banco recusa UPDATE e DELETE.
 *
 * <p>Exemplo: Ana tinha R$ 100 e pagou R$ 30. Na conta dela: valor -30.00, saldoDepois 70.00.
 */
@Entity
@Table(name = "lancamento")
public class LancamentoDomain {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private Long contaId;

	/** Nulo no depósito e no saldo inicial. */
	private Long transferenciaId;

	/** STRING grava o nome. O padrão gravaria a posição (0, 1...), e reordenar o enum trocaria o passado. */
	@Enumerated(EnumType.STRING)
	private TipoLancamentoEnum tipo;

	private BigDecimal valor;

	private BigDecimal saldoDepois;

	private Instant criadoEm;

	/** Exigido pelo JPA. */
	protected LancamentoDomain() {
	}

	/** Chame DEPOIS de mexer na conta: o saldo dela é copiado para {@code saldoDepois}. */
	LancamentoDomain(ContaDomain conta, TipoLancamentoEnum tipo, BigDecimal valor, Long transferenciaId, Instant agora) {
		this.contaId = conta.getId();
		this.transferenciaId = transferenciaId;
		this.tipo = tipo;
		this.valor = valor;
		this.saldoDepois = conta.getSaldo();
		this.criadoEm = agora.truncatedTo(ChronoUnit.MICROS); // a precisão que o banco guarda
	}

}
