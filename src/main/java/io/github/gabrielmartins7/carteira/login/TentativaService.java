package io.github.gabrielmartins7.carteira.login;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.stereotype.Service;

/**
 * Barra quem testa senhas sem parar. Sem limite, um programa testa milhares de senhas por hora.
 *
 * <p>São duas contagens, porque são dois ataques:
 * <pre>
 * muitas senhas, um e-mail     ana@... com 123456, senha123, ana2026...      barrado na 6ª (e-mail + endereço)
 * uma senha, muitos e-mails    123456 em ana@..., beto@..., carla@...        barrado na 101ª (só o endereço)
 * </pre>
 *
 * <p><b>Por que não contar só pelo e-mail?</b> Porque aí qualquer um trancaria a Ana para fora: bastaria errar a senha
 * dela cinco vezes. Com o endereço junto, quem erra só tranca a si mesmo. O preço: quem ataca de muitos endereços ao
 * mesmo tempo tem cinco tentativas em cada um.
 */
@Service
public class TentativaService {

	private final TentativaRepository tentativaRepository;

	private final TentativaProperties tentativaProperties;

	private final Clock clock;

	TentativaService(TentativaRepository tentativaRepository, TentativaProperties tentativaProperties, Clock clock) {
		this.tentativaRepository = tentativaRepository;
		this.tentativaProperties = tentativaProperties;
		this.clock = clock;
	}

	/**
	 * Conta ANTES de conferir a senha. Contando só os erros, depois, cem pedidos simultâneos passariam todos: nenhum
	 * teria errado ainda quando os outros perguntassem.
	 *
	 * <p>Vale também para e-mail que não existe. Se só os existentes fossem barrados, o 429 contaria quem é cliente.
	 */
	public void registrar(String email, String endereco) {
		barrarAcimaDe(tentativaProperties.porEmail(), porEmail(email, endereco));
		barrarAcimaDe(tentativaProperties.porEndereco(), porEndereco(endereco));
	}

	/** Entrou: a contagem do e-mail zera, e a do endereço perde só esta tentativa. */
	public void acertou(String email, String endereco) {
		tentativaRepository.apagar(porEmail(email, endereco));
		// Não zera a do endereço: senão, o ladrão entraria na conta dele mesmo a cada 100 tentativas para recomeçar.
		tentativaRepository.descontar(porEndereco(endereco));
	}

	public int apagarVencidas() {
		return tentativaRepository.apagarVencidas(clock.instant());
	}

	private void barrarAcimaDe(int limite, String chave) {
		Instant agora = clock.instant();
		var contagem = tentativaRepository.somar(chave, agora, agora.plus(tentativaProperties.janela()));
		if (contagem.tentativas() > limite) {
			throw new MuitasTentativasException(Duration.between(agora, contagem.venceEm()));
		}
	}

	private static String porEmail(String email, String endereco) {
		return HashUtils.sha256(email + "|" + endereco);
	}

	private static String porEndereco(String endereco) {
		return HashUtils.sha256(endereco);
	}

}
