package io.github.gabrielmartins7.carteira;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.LongStream;

import io.github.gabrielmartins7.carteira.usuario.Documentos;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Cria usuários com saldo direto no banco. Pela API, o BCrypt de 200 cadastros levaria vários segundos, e
 * aqui o assunto não é cadastro.
 */
@TestComponent
public class ContasDeTeste {

	private final JdbcTemplate jdbcTemplate;

	public ContasDeTeste(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	/** Exemplo: {@code comum("100")} cria um usuário com R$ 100 e devolve o id dele. */
	public long comum(String saldo) {
		return criar("COMUM", Documentos.cpf(), saldo);
	}

	public long lojista(String saldo) {
		return criar("LOJISTA", Documentos.cnpj(), saldo);
	}

	/** Vários usuários comuns com o mesmo saldo. */
	public List<Long> comuns(int quantos, String saldo) {
		return LongStream.range(0, quantos).mapToObj(i -> comum(saldo)).toList();
	}

	public BigDecimal saldo(long usuarioId) {
		return jdbcTemplate.queryForObject("SELECT saldo FROM conta WHERE usuario_id = ?", BigDecimal.class, usuarioId);
	}

	/** Quantas transferências ficaram registradas para quem recebeu. */
	public int recebidas(long usuarioId) {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM transferencia WHERE recebedor_id = ?", Integer.class,
				usuarioId);
	}

	private long criar(String tipo, String documento, String saldo) {
		// RETURNING: o PostgreSQL devolve o id gerado no próprio INSERT.
		Long id = jdbcTemplate.queryForObject("""
				INSERT INTO usuario (nome, tipo, documento, email, senha_hash, criado_em)
				VALUES ('Teste', ?, ?, ?, 'sem senha', now()) RETURNING id""",
				Long.class, tipo, documento, UUID.randomUUID() + "@exemplo.com");
		jdbcTemplate.update("INSERT INTO conta (usuario_id, saldo) VALUES (?, ?)", id, new BigDecimal(saldo));
		return id;
	}

}
