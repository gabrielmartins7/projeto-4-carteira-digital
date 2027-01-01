package io.github.gabrielmartins7.carteira;

import java.io.IOException;
import java.util.concurrent.ThreadLocalRandom;

import com.sun.net.httpserver.HttpExchange;
import io.github.gabrielmartins7.carteira.autorizador.AutorizadorFalso;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Sobe a API para o teste de carga: o código de verdade, um PostgreSQL descartável e serviços externos falsos.
 *
 * <pre>./mvnw spring-boot:test-run "-Dspring-boot.run.main-class=io.github.gabrielmartins7.carteira.CargaApplication"</pre>
 *
 * <p><b>Por que não usar os serviços do desafio?</b> Eles são públicos e de outra pessoa. Mandar centenas de pedidos
 * por segundo a um sistema que não é seu, sem autorização, é ataque, mesmo sem querer. E a medição seria da
 * internet, não da carteira.
 */
public class CargaApplication {

	public static void main(String[] args) {
		// Não ligar o banco do compose.yaml: a carga não pode sujar o seu.
		System.setProperty("spring.docker.compose.enabled", "false");
		SpringApplication.from(CarteiraApplication::main)
				.with(TestcontainersConfiguration.class, AdministradorDaCarga.class, ServicosImperfeitos.class).run(args);
	}

	/** Só o administrador deposita, e a API não promove ninguém. Este nasce direto no banco descartável, para o k6 usar. */
	@TestConfiguration(proxyBeanMethods = false)
	static class AdministradorDaCarga {

		@Bean
		ApplicationRunner criarAdministrador(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
			return argumentos -> jdbcTemplate.update("""
					INSERT INTO usuario (nome, tipo, documento, email, senha_hash, papel, criado_em)
					VALUES ('Administrador', 'COMUM', '52998224725', 'admin-da-carga@exemplo.com', ?, 'ADMIN', now())""",
					passwordEncoder.encode("senha-de-carga"));
		}

	}

	/** Nos testes, os falsos respondem na hora e sempre bem. Aqui eles se comportam como na vida real. */
	@TestConfiguration(proxyBeanMethods = false)
	static class ServicosImperfeitos {

		@Bean
		ApplicationRunner estragarOsServicos(AutorizadorFalso autorizadorFalso) {
			return argumentos -> {
				// Demora 50 ms. De cada 100 perguntas: 1 dá erro 500, 4 são "não" e 95 são "sim".
				autorizadorFalso.fazer(conversa -> {
					demorar();
					int sorteio = ThreadLocalRandom.current().nextInt(100);
					if (sorteio < 1) {
						ServidorFalso.responder(conversa, 500, "");
					}
					else if (sorteio < 5) {
						ServidorFalso.responder(conversa, 403, AutorizadorFalso.NAO_PODE);
					}
					else {
						ServidorFalso.responder(conversa, 200, AutorizadorFalso.PODE);
					}
				});
			};
		}

		private static void demorar() {
			try {
				Thread.sleep(50);
			}
			catch (InterruptedException interrompida) {
				Thread.currentThread().interrupt();
			}
		}

	}

}
