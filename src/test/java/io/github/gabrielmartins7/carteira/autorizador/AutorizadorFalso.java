package io.github.gabrielmartins7.carteira.autorizador;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Um autorizador de mentira, dentro do próprio teste, que responde o que a gente mandar.
 *
 * <p>O de verdade sorteia a resposta e depende da internet: os testes passariam num dia e falhariam no outro.
 * Este é um servidor HTTP de verdade, já incluído no Java, e não um mock do nosso cliente. Assim o limite de
 * tempo, a conexão recusada e a leitura do JSON são testados de fato.
 */
public class AutorizadorFalso {

	public static final String PODE = "{\"status\":\"success\",\"data\":{\"authorization\":true}}";

	public static final String NAO_PODE = "{\"status\":\"fail\",\"data\":{\"authorization\":false}}";

	/** O que fazer com cada pergunta que chega. */
	public interface Comportamento {
		void responder(HttpExchange conversa) throws IOException;
	}

	private final HttpServer servidor;

	/** Quantas perguntas chegaram desde o último {@link #autorizarTudo()}. */
	public final AtomicInteger perguntas = new AtomicInteger();

	// volatile: o teste muda numa thread, e o servidor lê em outra.
	private volatile Comportamento comportamento;

	AutorizadorFalso() throws IOException {
		autorizarTudo();
		// Porta 0 = o sistema escolhe uma livre. 500 = quantas conexões podem esperar na fila.
		servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 500);
		servidor.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		servidor.createContext("/", conversa -> {
			perguntas.incrementAndGet();
			try (conversa) {
				comportamento.responder(conversa);
			}
		});
		servidor.start();
	}

	String url() {
		return "http://127.0.0.1:" + servidor.getAddress().getPort() + "/authorize";
	}

	/** O comportamento normal. Chame no fim de cada teste que mudou alguma coisa. */
	public final void autorizarTudo() {
		sempre(200, PODE);
		perguntas.set(0);
	}

	public void sempre(int status, String corpo) {
		fazer(conversa -> responder(conversa, status, corpo));
	}

	public void fazer(Comportamento novo) {
		comportamento = novo;
	}

	public static void responder(HttpExchange conversa, int status, String corpo) throws IOException {
		byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
		conversa.getResponseHeaders().set("Content-Type", "application/json");
		conversa.sendResponseHeaders(status, bytes.length);
		conversa.getResponseBody().write(bytes);
	}

	/** O Spring chama sozinho ao encerrar, por causa do nome. */
	public void close() {
		servidor.stop(0);
	}

}
