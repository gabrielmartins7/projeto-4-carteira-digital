package io.github.gabrielmartins7.carteira;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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

	/**
	 * Roda o {@code exemplos/conferencia.sql}, o mesmo que você roda na mão, só para estes usuários.
	 * Lista vazia = saldo e extrato batem.
	 */
	public List<Map<String, Object>> divergencias(Long... usuarios) {
		try {
			String conferencia = Files.readString(Path.of("exemplos/conferencia.sql")).strip().replaceFirst(";$", "");
			return jdbcTemplate.queryForList("SELECT * FROM (" + conferencia + "\n) d WHERE usuario_id = ANY (?)",
					(Object) usuarios);
		}
		catch (IOException erro) {
			throw new UncheckedIOException(erro);
		}
	}

	private long criar(String tipo, String documento, String saldo) {
		// RETURNING: o PostgreSQL devolve o id gerado no próprio INSERT.
		Long id = jdbcTemplate.queryForObject("""
				INSERT INTO usuario (nome, tipo, documento, email, senha_hash, criado_em)
				VALUES ('Teste', ?, ?, ?, 'sem senha', now()) RETURNING id""",
				Long.class, tipo, documento, UUID.randomUUID() + "@exemplo.com");
		jdbcTemplate.update("INSERT INTO conta (usuario_id, saldo) VALUES (?, ?)", id, new BigDecimal(saldo));
		// O saldo também precisa de uma linha no extrato, senão a conferência acusaria estas contas.
		jdbcTemplate.update("""
				INSERT INTO lancamento (conta_id, tipo, valor, saldo_depois, criado_em)
				SELECT id, 'SALDO_INICIAL', saldo, saldo, now() FROM conta WHERE usuario_id = ? AND saldo > 0""", id);
		return id;
	}

}
