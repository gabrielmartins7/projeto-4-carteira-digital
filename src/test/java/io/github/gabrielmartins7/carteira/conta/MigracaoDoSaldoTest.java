package io.github.gabrielmartins7.carteira.conta;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import javax.sql.DataSource;

import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Os outros testes começam com o banco vazio, então nunca veriam a V3 rodar num banco que JÁ TEM contas, como
 * o seu. Este refaz a história num schema à parte (uma "pasta" de tabelas): para na V2, cria saldos e continua.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class MigracaoDoSaldoTest {

	@Autowired
	private DataSource dataSource;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	/** Cenário: Ana com R$ 40 e uma loja zerada, antes do extrato existir. Esperado: só Ana ganha a abertura. */
	@Test
	void quemJaTinhaSaldoGanhaUmaLinhaDeAbertura() {
		migrarAte("2");
		jdbcTemplate.execute("""
				INSERT INTO antigo.usuario (nome, tipo, documento, email, senha_hash, criado_em)
				VALUES ('Ana', 'COMUM', '52998224725', 'ana@exemplo.com', 'x', now()),
				       ('Loja', 'LOJISTA', '11222333000181', 'loja@exemplo.com', 'x', now());
				INSERT INTO antigo.conta (usuario_id, saldo) VALUES (1, 40), (2, 0);""");

		migrarAte("3");

		assertThat(jdbcTemplate.queryForList("SELECT conta_id FROM antigo.lancamento", Long.class)).containsExactly(1L);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT valor FROM antigo.lancamento WHERE tipo = 'SALDO_INICIAL' AND saldo_depois = valor",
				BigDecimal.class)).isEqualByComparingTo("40");
	}

	private void migrarAte(String versao) {
		Flyway.configure().dataSource(dataSource).schemas("antigo").target(versao).load().migrate();
	}

}
