package io.github.gabrielmartins7.carteira.usuario;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Teste de unidade: sem Spring e sem banco, roda em milissegundos. */
class DocumentoUtilsTest {

	@ParameterizedTest // roda o mesmo teste uma vez para cada valor da lista
	@ValueSource(strings = {"529.982.247-25", "52998224725", " 111.444.777-35 "})
	void aceitaCpfComOuSemMascara(String cpf) {
		assertThat(DocumentoUtils.cpfValido(DocumentoUtils.limpar(cpf))).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"529.982.247-26", // último dígito trocado
			"529.982.274-25", // dois números invertidos, o erro de digitação mais comum
			"111.111.111-11", // passa na conta, mas não existe
			"5299822472", // faltou um número
			"529a98224725", // letra no meio
			"" })
	void recusaCpfErrado(String cpf) {
		assertThat(DocumentoUtils.cpfValido(DocumentoUtils.limpar(cpf))).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"11.222.333/0001-81", // formato antigo, só números
			"12.ABC.345/01DE-35", // formato novo, o exemplo da Receita Federal
			"12abc34501de35" }) // minúsculas também servem
	void aceitaCnpjAntigoENovo(String cnpj) {
		assertThat(DocumentoUtils.cnpjValido(DocumentoUtils.limpar(cnpj))).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"11.222.333/0001-82",
			"12.ABC.345/01DE-36",
			"12.ABC.345/01DE-3X", // os dois últimos são sempre números
			"00.000.000/0000-00",
			"529.982.247-25" }) // um CPF não serve como CNPJ
	void recusaCnpjErrado(String cnpj) {
		assertThat(DocumentoUtils.cnpjValido(DocumentoUtils.limpar(cnpj))).isFalse();
	}

	@Test
	void escondeOCpfEMostraOCnpj() {
		assertThat(DocumentoUtils.exibir("52998224725")).isEqualTo("***.982.247-**");
		assertThat(DocumentoUtils.exibir("12ABC34501DE35")).isEqualTo("12.ABC.345/01DE-35");
	}

}
