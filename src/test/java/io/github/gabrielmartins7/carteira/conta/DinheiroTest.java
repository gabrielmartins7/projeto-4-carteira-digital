package io.github.gabrielmartins7.carteira.conta;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** Não testa o nosso código: registra por que o saldo é BigDecimal, e não double. */
class DinheiroTest {

	/** Cenário: soma 10 centavos dez vezes. O esperado seria 1. Com double, não dá 1. */
	@Test
	void doubleErraCentavos() {
		double total = 0;
		for (int i = 0; i < 10; i++) {
			total += 0.10;
		}
		// O computador guarda em base 2, e 0,10 em base 2 é uma dízima, como 1/3 em base 10.
		assertThat(total).isEqualTo(0.9999999999999999);
	}

	@Test
	void bigDecimalAcerta() {
		BigDecimal total = BigDecimal.ZERO;
		for (int i = 0; i < 10; i++) {
			total = total.add(new BigDecimal("0.10")); // BigDecimal não muda: add devolve outro
		}
		assertThat(total).isEqualByComparingTo("1");
	}

	/** As duas armadilhas do BigDecimal. */
	@Test
	void cuidadosComBigDecimal() {
		assertThat(new BigDecimal(0.10)).isNotEqualTo(new BigDecimal("0.10")); // sem aspas, já chega errado
		assertThat(new BigDecimal("10").equals(new BigDecimal("10.00"))).isFalse(); // equals compara as casas
		assertThat(new BigDecimal("10").compareTo(new BigDecimal("10.00"))).isZero(); // compareTo, só o valor
	}

}
