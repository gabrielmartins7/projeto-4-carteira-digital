package io.github.gabrielmartins7.carteira.transferencia;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

/** Uma transferência aceita. Não tem nenhum método que altere: o que aconteceu, aconteceu. */
@Entity
public class Transferencia {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private Long pagadorId;

	private Long recebedorId;

	private BigDecimal valor;

	private Instant criadaEm;

	/** Exigido pelo JPA. */
	protected Transferencia() {
	}

	Transferencia(PedidoDeTransferencia pedido, Instant agora) {
		this.pagadorId = pedido.payer();
		this.recebedorId = pedido.payee();
		this.valor = pedido.value().setScale(2); // 10 vira 10.00. A validação já garantiu no máximo 2 casas.
		this.criadaEm = agora.truncatedTo(ChronoUnit.MICROS); // a precisão que o banco guarda
	}

	public Long getId() {
		return id;
	}

	public Long getPagadorId() {
		return pagadorId;
	}

	public Long getRecebedorId() {
		return recebedorId;
	}

	public BigDecimal getValor() {
		return valor;
	}

	public Instant getCriadaEm() {
		return criadaEm;
	}

}
