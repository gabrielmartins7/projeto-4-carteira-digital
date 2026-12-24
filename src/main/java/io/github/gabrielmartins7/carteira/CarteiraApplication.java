package io.github.gabrielmartins7.carteira;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Ponto de partida da API da carteira digital.
 *
 * <p>{@code @SpringBootApplication} procura controllers, services e repositories a partir deste pacote
 * para dentro. Exemplo: {@code carteira.usuario.UsuarioService} é encontrado; {@code outro.pacote.X}, não.
 */
@SpringBootApplication
public class CarteiraApplication {

	public static void main(String[] args) {
		SpringApplication.run(CarteiraApplication.class, args);
	}

}
