package io.github.gabrielmartins7.carteira.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import io.github.gabrielmartins7.carteira.ContasDeTeste;
import io.github.gabrielmartins7.carteira.TestcontainersConfiguration;
import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import io.github.gabrielmartins7.carteira.transferencia.PedidoDeTransferenciaDTO;
import io.github.gabrielmartins7.carteira.transferencia.TransferenciaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeType;

/** O dinheiro e o evento andam juntos: ou ficam os dois no banco, ou nenhum. */
@Import({TestcontainersConfiguration.class, ContasDeTeste.class})
@SpringBootTest
class OutboxTest {

	@Autowired
	private TransferenciaService transferenciaService;

	@Autowired
	private OutboxService outboxService;

	/** O repository de verdade, mas que o teste pode mandar falhar. */
	@MockitoSpyBean
	private EventoDeSaidaRepository eventoDeSaidaRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private ContasDeTeste contasDeTeste;

	private long ana;

	private long beto;

	@BeforeEach
	void preparar() {
		ana = contasDeTeste.comum("100");
		beto = contasDeTeste.comum("0");
	}

	@Test
	void transferenciaGravaUmEventoPendente() {
		transferir("30", UUID.randomUUID());

		assertThat(eventosPara(beto)).singleElement().satisfies(evento -> {
			assertThat(evento).containsEntry("tipo", "transferencia.feita").containsEntry("publicado_em", null)
					.containsEntry("valor", "30.00")
					.containsEntry("chave", Long.toString(beto));
			// Data em texto, no padrão ISO. Como número, cada linguagem leria de um jeito.
			assertThat(evento.get("ocorrida_em").toString()).matches("\\d{4}-\\d{2}-\\d{2}T.*Z");
			assertThat(evento.get("evento_id").toString()).isEqualTo(evento.get("id_no_json"));
		});
	}

	/**
	 * O <b>teste de contrato</b>: o JSON que sai daqui tem os mesmos campos, com os mesmos tipos, do exemplo oficial. O
	 * serviço de notificações tem uma cópia do exemplo e testa que consegue ler. Quem mudar o formato quebra este teste,
	 * e não o programa do outro time, em produção.
	 */
	@Test
	void oEventoTemOFormatoCombinado() throws Exception {
		transferir("30", UUID.randomUUID());

		String gerado = jdbcTemplate.queryForObject(
				"SELECT conteudo::text FROM evento_de_saida WHERE (conteudo->>'recebedorId')::bigint = ?", String.class, beto);
		String exemplo = Files.readString(Path.of("exemplos/eventos/transferencia-feita-v1.json"));
		assertThat(formato(gerado)).isEqualTo(formato(exemplo));
		assertThat(jsonMapper.readTree(gerado).get("versao")).isEqualTo(jsonMapper.readTree(exemplo).get("versao"));
	}

	/** Exemplo: {@code {"valor": 30.00, "eventoId": "7c9e..."}} vira {@code {eventoId=STRING, valor=NUMBER}}. */
	private Map<String, JsonNodeType> formato(String json) {
		Map<String, JsonNodeType> formato = new TreeMap<>();
		jsonMapper.readTree(json).properties().forEach(campo -> formato.put(campo.getKey(), campo.getValue().getNodeType()));
		return formato;
	}

	/** Cenário: clique duplo. Esperado: um pagamento e um evento só. */
	@Test
	void pedidoRepetidoNaoGravaOutroEvento() {
		UUID chave = UUID.randomUUID();
		transferir("30", chave);
		transferir("30", chave);
		assertThat(eventosPara(beto)).hasSize(1);
	}

	/** Cenário: sem saldo. Esperado: nada de "transferência feita" para o que não foi feito. */
	@Test
	void transferenciaRecusadaNaoGravaEvento() {
		assertThatThrownBy(() -> transferir("500", UUID.randomUUID())).isInstanceOf(RegraVioladaException.class);
		assertThat(eventosPara(beto)).isEmpty();
	}

	/** Cenário: gravar o evento falha. Esperado: o dinheiro, que já tinha sido movido na transação, volta. */
	@Test
	void seOEventoNaoGravaODinheiroVolta() {
		doThrow(new IllegalStateException("falha provocada")).when(eventoDeSaidaRepository).save(any());

		assertThatThrownBy(() -> transferir("30", UUID.randomUUID())).hasMessage("falha provocada");

		assertThat(contasDeTeste.saldo(ana)).isEqualByComparingTo("100");
		assertThat(contasDeTeste.saldo(beto)).isEqualByComparingTo("0");
		assertThat(contasDeTeste.recebidas(beto)).isZero();
	}

	/** Gravar fora de uma transação separaria o evento do dinheiro. Tem que dar erro, e não funcionar. */
	@Test
	void gravarSemTransacaoDaErro() {
		assertThatThrownBy(() -> outboxService.gravar(UUID.randomUUID(), "teste", "1", Map.of()))
				.isInstanceOf(IllegalTransactionStateException.class);
	}

	private void transferir(String valor, UUID chave) {
		transferenciaService.transferir(new PedidoDeTransferenciaDTO(new BigDecimal(valor), ana, beto), chave);
	}

	private List<Map<String, Object>> eventosPara(long recebedorId) {
		return jdbcTemplate.queryForList("""
				SELECT evento_id, tipo, chave, publicado_em, conteudo->>'valor' AS valor,
				       conteudo->>'eventoId' AS id_no_json, conteudo->>'ocorridaEm' AS ocorrida_em
				FROM evento_de_saida WHERE (conteudo->>'recebedorId')::bigint = ?""", recebedorId);
	}

}
