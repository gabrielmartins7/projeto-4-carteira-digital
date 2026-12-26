package io.github.gabrielmartins7.carteira.usuario;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/**
 * Validação própria, para o que as anotações prontas ({@code @NotBlank}, {@code @Size}) não fazem.
 *
 * <p>Vai na CLASSE, e não num campo, porque o documento certo depende de outro campo, o tipo:
 * o mesmo "52998224725" vale para um usuário comum e não vale para um lojista.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = CadastroValido.Validador.class)
@interface CadastroValido {

	// Os três são exigidos pelo Bean Validation, mesmo sem uso aqui.
	String message() default "inválido";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

	class Validador implements ConstraintValidator<CadastroValido, CadastroDeUsuarioDTO> {

		/** O BCrypt só considera os primeiros 72 BYTES. "a" ocupa 1 byte; "ã" ocupa 2. */
		private static final int MAXIMO_DE_BYTES_DA_SENHA = 72;

		@Override
		public boolean isValid(CadastroDeUsuarioDTO cadastro, ConstraintValidatorContext contexto) {
			contexto.disableDefaultConstraintViolation(); // vamos apontar o campo, e não a classe
			return documentoValido(cadastro, contexto) & senhaCabe(cadastro, contexto); // & confere os dois sempre
		}

		private static boolean documentoValido(CadastroDeUsuarioDTO cadastro, ConstraintValidatorContext contexto) {
			if (cadastro.tipo() == null || cadastro.documento() == null || cadastro.documento().isEmpty()) {
				return true; // as anotações dos campos já reclamam do que falta
			}
			return switch (cadastro.tipo()) {
				case COMUM -> DocumentoUtils.cpfValido(cadastro.documento())
						|| erro(contexto, "documento", "CPF inválido");
				case LOJISTA -> DocumentoUtils.cnpjValido(cadastro.documento())
						|| erro(contexto, "documento", "CNPJ inválido");
			};
		}

		private static boolean senhaCabe(CadastroDeUsuarioDTO cadastro, ConstraintValidatorContext contexto) {
			return cadastro.senha() == null
					|| cadastro.senha().getBytes(StandardCharsets.UTF_8).length <= MAXIMO_DE_BYTES_DA_SENHA
					|| erro(contexto, "senha", "senha longa demais: use até 72 letras sem acento");
		}

		/** Sempre devolve false, para caber no {@code ||} de quem chama. */
		private static boolean erro(ConstraintValidatorContext contexto, String campo, String mensagem) {
			contexto.buildConstraintViolationWithTemplate(mensagem).addPropertyNode(campo).addConstraintViolation();
			return false;
		}

	}

}
