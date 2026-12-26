package io.github.gabrielmartins7.carteira;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Um serviço externo de mentira, dentro do próprio teste, que responde o que a gente mandar.
 *
 * <p>Os de verdade sorteiam a resposta e dependem da internet: os testes passariam num dia e falhariam no outro.
 * Este é um servidor HTTP de verdade, já incluído no Java, e não um mock do nosso cliente. Assim o limite de
 * tempo, a conexão recusada e a leitura do JSON são testados de fato.
 */
public class ServidorFalso {

	/** O que fazer com cada pergunta que chega. */
	public interface Comportamento {
		void responder(HttpExchange conversa) throws IOException;
	}

	private final HttpServer servidor;

	/** Quantas chamadas chegaram desde o último {@link #voltarAoNormal()}. */
	public final AtomicInteger chamadas = new AtomicInteger();

	// volatile: o teste muda numa thread, e o servidor lê em outra.
	private volatile Comportamento comportamento;

	private final Comportamento normal;

	protected ServidorFalso(int status, String corpo) throws IOException {
		normal = conversa -> responder(conversa, status, corpo);
		voltarAoNormal();
		// Porta 0 = o sistema escolhe uma livre. 500 = quantas conexões podem esperar na fila.
		servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 500);
		servidor.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		servidor.createContext("/", conversa -> {
			chamadas.incrementAndGet();
			try (conversa) {
				comportamento.responder(conversa);
			}
		});
		servidor.start();
	}

	public String url() {
		return "http://127.0.0.1:" + servidor.getAddress().getPort() + "/";
	}

	/** O comportamento normal. Chame no fim de cada teste que mudou alguma coisa. */
	public final void voltarAoNormal() {
		comportamento = normal;
		chamadas.set(0);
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
		conversa.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length); // -1 = sem corpo
		if (bytes.length > 0) {
			conversa.getResponseBody().write(bytes);
		}
	}

	/** O Spring chama sozinho ao encerrar, por causa do nome. */
	public void close() {
		servidor.stop(0);
	}

}
