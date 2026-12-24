package io.github.gabrielmartins7.carteira;

import org.springframework.boot.SpringApplication;

/**
 * Sobe a API de verdade, mas com o PostgreSQL descartável dos testes em vez do seu, do compose.yaml.
 *
 * <pre>./mvnw spring-boot:test-run "-Dspring-boot.run.arguments=--spring.docker.compose.enabled=false"</pre>
 *
 * <p>Bom para experimentar sem sujar o seu banco: ao desligar, tudo some.
 */
public class TestCarteiraApplication {

	public static void main(String[] args) {
		SpringApplication.from(CarteiraApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
