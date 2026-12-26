package io.github.gabrielmartins7.carteira.usuario;

import java.util.Locale;

/**
 * Contas com CPF e CNPJ. Só funções puras: recebem um texto e devolvem um resultado, sem banco nem Spring.
 *
 * <p>Os dois últimos números de um CPF ou CNPJ são <b>dígitos verificadores</b>: uma conta feita com os
 * anteriores. Eles pegam erro de digitação, mas não provam que o documento existe nem que é da pessoa.
 */
final class DocumentoUtils {

	private static final int TAMANHO_CNPJ = 14;

	private DocumentoUtils() {
	}

	/** Tira a máscara. Exemplo: {@code "529.982.247-25"} vira {@code "52998224725"}. */
	static String limpar(String digitado) {
		// Tira só ponto, traço, barra e espaço. Tirar "tudo que não é número" aceitaria "529x98224725".
		// Locale.ROOT: em turco, a maiúscula de "i" é "İ". O resultado não pode depender da máquina.
		return digitado.replaceAll("[.\\-/\\s]", "").toUpperCase(Locale.ROOT);
	}

	static boolean cpfValido(String limpo) {
		return limpo.matches("[0-9]{11}") && !repetido(limpo) && digitosConferem(limpo, 11);
	}

	/**
	 * Desde julho de 2026, os CNPJs novos podem ter LETRAS nas 12 primeiras posições. Os antigos continuam
	 * valendo. Exemplo da Receita Federal: {@code 12.ABC.345/01DE-35}.
	 */
	static boolean cnpjValido(String limpo) {
		return limpo.matches("[0-9A-Z]{12}[0-9]{2}") && !repetido(limpo) && digitosConferem(limpo, 9);
	}

	/**
	 * Como o documento aparece nas respostas. O CPF é dado pessoal, então mostramos só o meio:
	 * {@code ***.982.247-**}. O CNPJ é público e sai inteiro: {@code 12.ABC.345/01DE-35}.
	 */
	static String exibir(String limpo) {
		return limpo.length() == TAMANHO_CNPJ
				? limpo.replaceFirst("(..)(...)(...)(....)(..)", "$1.$2.$3/$4-$5")
				: limpo.replaceFirst("...(...)(...)..", "***.$1.$2-**");
	}

	/** 111.111.111-11 passa na conta dos dígitos, mas a Receita não emite números repetidos. */
	private static boolean repetido(String limpo) {
		return limpo.chars().distinct().count() == 1;
	}

	/** O primeiro verificador é calculado sem os dois últimos; o segundo já inclui o primeiro. */
	private static boolean digitosConferem(String limpo, int maiorPeso) {
		int tamanho = limpo.length();
		return digito(limpo.substring(0, tamanho - 2), maiorPeso) == limpo.charAt(tamanho - 2) - '0'
				&& digito(limpo.substring(0, tamanho - 1), maiorPeso) == limpo.charAt(tamanho - 1) - '0';
	}

	/**
	 * A conta oficial (módulo 11): da direita para a esquerda, multiplica por 2, 3, 4... e soma tudo.
	 *
	 * <p>Exemplo com "123": 3×2 + 2×3 + 1×4 = 16. 16 % 11 = 5. Dígito: 11 - 5 = 6.
	 *
	 * <p>No CPF o peso vai até 11. No CNPJ, depois do 9 ele volta para o 2. Letras usam o código da tabela
	 * ASCII menos 48: '0' vale 0, '9' vale 9, 'A' vale 17. Por isso a mesma conta serve para os dois formatos.
	 */
	static int digito(String base, int maiorPeso) {
		int soma = 0;
		int peso = 2;
		for (int i = base.length() - 1; i >= 0; i--) {
			soma += (base.charAt(i) - '0') * peso;
			peso = peso == maiorPeso ? 2 : peso + 1;
		}
		int resto = soma % 11;
		return resto < 2 ? 0 : 11 - resto;
	}

}
