package io.github.gabrielmartins7.carteira.conta;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Junta três validações numa anotação só, para depósito e transferência usarem a mesma regra.
 * <ul>
 * <li>{@code -10} e {@code 0}: recusados. Transferir -10 seria TIRAR dinheiro do outro.</li>
 * <li>{@code 0.005}: recusado. O banco arredondaria para 0.01 sem avisar.</li>
 * <li>{@code 10}, {@code 10.5} e {@code 10.50}: aceitos.</li>
 * </ul>
 */
@NotNull(message = "informe o valor")
@Positive(message = "use um valor maior que zero")
@Digits(integer = 10, fraction = 2, message = "use até 10 dígitos e 2 casas decimais")
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = {}) // vazio: não tem validador próprio, só reúne os de cima
public @interface ValorEmReais {

	String message() default "valor inválido";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
