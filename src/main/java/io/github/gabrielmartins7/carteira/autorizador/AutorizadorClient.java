package io.github.gabrielmartins7.carteira.autorizador;

import io.github.gabrielmartins7.carteira.erro.RegraVioladaException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Pergunta a um serviço externo se a transferência pode acontecer. É o autorizador do desafio do PicPay, que
 * sorteia a resposta. Num sistema real, seria a análise de fraude.
 * <pre>
 * 200 { "status": "success", "data": { "authorization": true  } }   pode
 * 403 { "status": "fail",    "data": { "authorization": false } }   não pode
 * </pre>
 *
 * <p>Há TRÊS resultados, e não dois. O terceiro é "não sei": demorou, caiu ou respondeu algo estranho.
 * <pre>
 * pode      segue
 * não pode  422, e tentar já em seguida costuma dar no mesmo
 * não sei   503, e NÃO transfere: na dúvida, com dinheiro, a resposta é não
 * </pre>
 */
@Component
public class AutorizadorClient {

	private static final Logger LOG = LoggerFactory.getLogger(AutorizadorClient.class);

	private final RestClient autorizadorRestClient;

	private final AutorizadorProperties autorizadorProperties;

	AutorizadorClient(RestClient autorizadorRestClient, AutorizadorProperties autorizadorProperties) {
		this.autorizadorRestClient = autorizadorRestClient;
		this.autorizadorProperties = autorizadorProperties;
	}

	/** Volta em silêncio se pode; senão, lança a exceção que explica. */
	public void autorizar() {
		Resposta resposta = perguntar();
		Boolean autorizada = resposta.corpo() == null || resposta.corpo().data() == null ? null
				: resposta.corpo().data().authorization();

		if (Boolean.TRUE.equals(autorizada) && resposta.status().is2xxSuccessful()) {
			return;
		}
		// Só é "não" se o autorizador DISSE não. Um 403 com outro corpo pode ser um firewall no caminho.
		if (Boolean.FALSE.equals(autorizada)) {
			throw new RegraVioladaException("autorizacao", "transferência não autorizada");
		}
		LOG.warn("Autorizador respondeu {} com um corpo que não entendemos", resposta.status().value());
		throw new AutorizadorForaException(null);
	}

	private Resposta perguntar() {
		try {
			// exchange = nós olhamos o status. O retrieve() lançaria exceção no 403, que aqui é resposta normal.
			return autorizadorRestClient.get().uri(autorizadorProperties.url()).exchange((pedido, resposta) ->
					new Resposta(resposta.getStatusCode(), resposta.bodyTo(Corpo.class)));
		}
		catch (RestClientException erro) { // demorou, recusou a conexão ou não mandou JSON
			LOG.warn("Autorizador fora: {}", erro.getMessage());
			throw new AutorizadorForaException(erro);
		}
	}

	private record Resposta(HttpStatusCode status, Corpo corpo) {
	}

	/** O formato do JSON deles. {@code Boolean}, e não {@code boolean}: se faltar, vem null, e não um falso "não". */
	private record Corpo(String status, Dados data) {
	}

	private record Dados(Boolean authorization) {
	}

}
