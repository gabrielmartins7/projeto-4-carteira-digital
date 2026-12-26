package io.github.gabrielmartins7.carteira.transferencia;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * LABORATÓRIO: quatro formas de transferir sem perder dinheiro, com o SQL à mostra. Fica só nos testes; a
 * escolhida para a API está em {@link TransferenciaService}.
 *
 * <pre>
 *  forma             ideia                                              se outro mexeu na conta antes
 *  UPDATE_ATOMICO    o banco faz a conta: saldo = saldo - 30            espera e usa o saldo novo
 *  FOR_UPDATE        tranca a linha ANTES de ler                        espera e lê o saldo novo
 *  VERSAO            lê sem trancar; ao gravar, confere a versão        desfaz e tenta de novo
 *  SERIALIZABLE      o banco vigia e recusa o que não caberia em fila   desfaz e tenta de novo
 * </pre>
 * As duas primeiras são PESSIMISTAS (supõem que haverá disputa e fazem fila). As duas últimas são OTIMISTAS
 * (supõem que não haverá e, se houver, refazem).
 *
 * <p>Não escrevem no extrato, para medir só o custo de proteger o saldo.
 *
 * <p>Todas mexem nas contas em ordem de id, para não haver deadlock. Veja {@link TravasTest}.
 */
class QuatroFormas {

	enum Forma {
		UPDATE_ATOMICO, FOR_UPDATE, VERSAO, SERIALIZABLE
	}

	private final JdbcTemplate jdbcTemplate;

	/** O isolamento da aplicação: READ COMMITTED. */
	private final TransactionTemplate transacaoComum;

	private final TransactionTemplate transacaoSerializable;

	/** Quantas vezes foi preciso desfazer e tentar de novo. */
	final AtomicInteger repeticoes = new AtomicInteger();

	QuatroFormas(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
		this.jdbcTemplate = jdbcTemplate;
		this.transacaoComum = new TransactionTemplate(transactionManager);
		this.transacaoSerializable = new TransactionTemplate(transactionManager);
		this.transacaoSerializable.setIsolationLevel(TransactionDefinition.ISOLATION_SERIALIZABLE);
	}

	/** Devolve true se transferiu e false se faltou saldo. */
	boolean transferir(Forma forma, long pagador, long recebedor, BigDecimal valor) {
		return switch (forma) {
			case UPDATE_ATOMICO -> transacaoComum.execute(transacao -> {
				boolean transferiu = updateAtomico(pagador, recebedor, valor);
				if (!transferiu) {
					transacao.setRollbackOnly(); // o crédito pode já ter sido feito: desfaz tudo
				}
				return transferiu;
			});
			case FOR_UPDATE -> transacaoComum.execute(transacao -> forUpdate(pagador, recebedor, valor));
			// O "tentar de novo" fica POR FORA da transação: cada tentativa abre outra e lê tudo outra vez.
			case VERSAO -> repetindo(() -> transacaoComum.execute(t -> versao(pagador, recebedor, valor)));
			case SERIALIZABLE -> repetindo(() -> transacaoSerializable.execute(t -> lerEGravar(pagador, recebedor, valor)));
		};
	}

	/**
	 * FORMA 1. Não há leitura no Java, logo não há saldo velho. Conferir e debitar são um comando só.
	 * Se faltar saldo, o WHERE não acha a linha e o UPDATE devolve 0 linhas alteradas.
	 */
	private boolean updateAtomico(long pagador, long recebedor, BigDecimal valor) {
		boolean debitou;
		if (pagador < recebedor) { // sempre a conta de menor id primeiro
			debitou = debitar(pagador, valor);
			creditar(recebedor, valor);
		}
		else {
			creditar(recebedor, valor);
			debitou = debitar(pagador, valor);
		}
		if (debitou) {
			registrar(pagador, recebedor, valor);
		}
		return debitou;
	}

	private boolean debitar(long usuario, BigDecimal valor) {
		return jdbcTemplate.update("UPDATE conta SET saldo = saldo - ? WHERE usuario_id = ? AND saldo >= ?",
				valor, usuario, valor) == 1;
	}

	private void creditar(long usuario, BigDecimal valor) {
		jdbcTemplate.update("UPDATE conta SET saldo = saldo + ? WHERE usuario_id = ?", valor, usuario);
	}

	/**
	 * FORMA 2. FOR UPDATE = "vou alterar estas linhas". Quem chegar depois espera AQUI, antes de ler. Quando a
	 * vez dele chega, ele já lê o saldo atualizado. O resto do código é igual ao da versão ingênua.
	 */
	private boolean forUpdate(long pagador, long recebedor, BigDecimal valor) {
		List<Map<String, Object>> contas = jdbcTemplate.queryForList(
				"SELECT usuario_id, saldo FROM conta WHERE usuario_id IN (?, ?) ORDER BY usuario_id FOR UPDATE",
				pagador, recebedor);
		return gravar(contas, pagador, recebedor, valor);
	}

	/**
	 * FORMA 3. É o que o {@code @Version} do JPA faz por baixo:
	 * <pre>
	 * lê:    saldo 100, versão 7
	 * grava: UPDATE ... SET saldo = 70, versao = 8 WHERE usuario_id = 1 AND versao = 7
	 *        1 linha  = ninguém mexeu
	 *        0 linhas = alguém gravou no meio (a versão já é 8). Desfaz e tenta de novo.
	 * </pre>
	 */
	private boolean versao(long pagador, long recebedor, BigDecimal valor) {
		List<Map<String, Object>> contas = jdbcTemplate.queryForList(
				"SELECT usuario_id, saldo, versao FROM conta WHERE usuario_id IN (?, ?) ORDER BY usuario_id",
				pagador, recebedor);
		if (saldoDe(contas, pagador).compareTo(valor) < 0) {
			return false;
		}
		for (Map<String, Object> conta : contas) {
			int linhas = jdbcTemplate.update(
					"UPDATE conta SET saldo = ?, versao = versao + 1 WHERE usuario_id = ? AND versao = ?",
					saldoNovo(conta, pagador, valor), conta.get("usuario_id"), conta.get("versao"));
			if (linhas == 0) {
				throw new OptimisticLockingFailureException("a conta mudou depois da leitura");
			}
		}
		registrar(pagador, recebedor, valor);
		return true;
	}

	/**
	 * FORMA 4. O MESMO código da versão ingênua, sem trava nem versão! Quem protege é o isolamento: se outra
	 * transação alterou a linha depois da nossa leitura, o PostgreSQL recusa a nossa com o erro 40001
	 * ("could not serialize access"). Tentar de novo não é opcional: faz parte do uso deste isolamento.
	 */
	private boolean lerEGravar(long pagador, long recebedor, BigDecimal valor) {
		List<Map<String, Object>> contas = jdbcTemplate.queryForList(
				"SELECT usuario_id, saldo FROM conta WHERE usuario_id IN (?, ?) ORDER BY usuario_id",
				pagador, recebedor);
		return gravar(contas, pagador, recebedor, valor);
	}

	/** Decide no Java e grava o resultado, como a versão ingênua. Só é seguro com alguma das proteções acima. */
	private boolean gravar(List<Map<String, Object>> contas, long pagador, long recebedor, BigDecimal valor) {
		if (saldoDe(contas, pagador).compareTo(valor) < 0) {
			return false;
		}
		for (Map<String, Object> conta : contas) {
			jdbcTemplate.update("UPDATE conta SET saldo = ? WHERE usuario_id = ?", saldoNovo(conta, pagador, valor),
					conta.get("usuario_id"));
		}
		registrar(pagador, recebedor, valor);
		return true;
	}

	private void registrar(long pagador, long recebedor, BigDecimal valor) {
		jdbcTemplate.update("""
				INSERT INTO transferencia (pagador_id, recebedor_id, valor, criada_em, chave_idempotencia)
				VALUES (?, ?, ?, now(), gen_random_uuid())""", pagador, recebedor, valor);
	}

	/**
	 * Repete até conseguir. Num sistema real haveria um limite de tentativas; aqui queremos contar quantas são.
	 *
	 * <p>A pausa é SORTEADA: se todos esperassem o mesmo tempo, voltariam juntos e bateriam de novo.
	 */
	private boolean repetindo(Supplier<Boolean> tentativa) {
		while (true) {
			try {
				return tentativa.get();
			}
			catch (ConcurrencyFailureException outroChegouAntes) {
				repeticoes.incrementAndGet();
				try {
					Thread.sleep(ThreadLocalRandom.current().nextInt(1, 20));
				}
				catch (InterruptedException interrompida) {
					throw new IllegalStateException(interrompida);
				}
			}
		}
	}

	private static BigDecimal saldoDe(List<Map<String, Object>> contas, long usuario) {
		return contas.stream().filter(conta -> conta.get("usuario_id").equals(usuario))
				.map(conta -> (BigDecimal) conta.get("saldo")).findFirst().orElseThrow();
	}

	private static BigDecimal saldoNovo(Map<String, Object> conta, long pagador, BigDecimal valor) {
		BigDecimal saldo = (BigDecimal) conta.get("saldo");
		return conta.get("usuario_id").equals(pagador) ? saldo.subtract(valor) : saldo.add(valor);
	}

}
