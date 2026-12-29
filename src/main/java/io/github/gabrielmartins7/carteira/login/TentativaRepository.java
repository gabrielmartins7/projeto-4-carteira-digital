package io.github.gabrielmartins7.carteira.login;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL direto, sem entidade: somar 1 precisa ser um comando só, e o JPA faria dois (ler e depois gravar). */
@Repository
class TentativaRepository {

	private final JdbcClient jdbcClient;

	TentativaRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	record Contagem(int tentativas, Instant venceEm) {
	}

	/**
	 * Soma 1 e devolve quantas já são. A primeira cria a linha, e uma linha vencida recomeça do 1.
	 *
	 * <p>{@code ON CONFLICT} = "se a chave já existe, atualize em vez de dar erro". Num comando só, cem pedidos juntos
	 * recebem 1, 2, 3... 100. Lendo primeiro e gravando depois, vários leriam "4" e passariam todos.
	 */
	Contagem somar(String chave, Instant agora, Instant venceEm) {
		return jdbcClient.sql("""
				INSERT INTO tentativa_de_login AS t (chave, tentativas, vence_em) VALUES (:chave, 1, :venceEm)
				ON CONFLICT (chave) DO UPDATE SET
				    tentativas = CASE WHEN t.vence_em <= :agora THEN 1 ELSE t.tentativas + 1 END,
				    vence_em   = CASE WHEN t.vence_em <= :agora THEN :venceEm ELSE t.vence_em END
				RETURNING tentativas, vence_em""")
				.param("chave", chave).param("agora", utc(agora)).param("venceEm", utc(venceEm))
				.query((linha, numero) -> new Contagem(linha.getInt("tentativas"),
						linha.getObject("vence_em", OffsetDateTime.class).toInstant()))
				.single();
	}

	void descontar(String chave) {
		jdbcClient.sql("UPDATE tentativa_de_login SET tentativas = tentativas - 1 WHERE chave = :chave AND tentativas > 0")
				.param("chave", chave).update();
	}

	void apagar(String chave) {
		jdbcClient.sql("DELETE FROM tentativa_de_login WHERE chave = :chave").param("chave", chave).update();
	}

	int apagarVencidas(Instant agora) {
		return jdbcClient.sql("DELETE FROM tentativa_de_login WHERE vence_em <= :agora").param("agora", utc(agora))
				.update();
	}

	/** O driver do PostgreSQL não aceita Instant direto. */
	private static OffsetDateTime utc(Instant instante) {
		return instante.atOffset(ZoneOffset.UTC);
	}

}
