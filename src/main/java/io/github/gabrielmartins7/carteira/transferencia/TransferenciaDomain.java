package io.github.gabrielmartins7.carteira.transferencia;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Uma transferência aceita. Não tem nenhum método que altere: o que aconteceu, aconteceu. */
@Entity
@Table(name = "transferencia")
public class TransferenciaDomain {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private Long pagadorId;

	private Long recebedorId;

	private BigDecimal valor;

	private Instant criadaEm;

	/** Quem chama inventa uma por pagamento. Nula só nas transferências anteriores à V4. */
	private UUID chaveIdempotencia;

	/** Exigido pelo JPA. */
	protected TransferenciaDomain() {
	}

	TransferenciaDomain(PedidoDeTransferenciaDTO pedido, UUID chave, Instant agora) {
		this.chaveIdempotencia = chave;
		this.pagadorId = pedido.payer();
		this.recebedorId = pedido.payee();
		this.valor = pedido.value().setScale(2); // 10 vira 10.00. A validação já garantiu no máximo 2 casas.
		this.criadaEm = agora.truncatedTo(ChronoUnit.MICROS); // a precisão que o banco guarda
	}

	/**
	 * O pedido é o mesmo que gerou esta transferência? O pagador nem entra na conta: a busca já foi por ele.
	 *
	 * <p>{@code compareTo}, e não {@code equals}: 30 e 30.00 são o mesmo dinheiro.
	 */
	boolean corresponde(PedidoDeTransferenciaDTO pedido) {
		return recebedorId.equals(pedido.payee()) && valor.compareTo(pedido.value()) == 0;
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
