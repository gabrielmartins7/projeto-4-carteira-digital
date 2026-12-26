package io.github.gabrielmartins7.carteira.usuario;

import java.util.Locale;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * O corpo do {@code POST /usuarios}. Exemplo:
 * <pre>
 * { "tipo": "COMUM", "nome": "Ana Souza", "documento": "529.982.247-25",
 *   "email": "ana@exemplo.com", "senha": "uma-senha-boa" }
 * </pre>
 */
@CadastroValido
public record CadastroDeUsuarioDTO(

		@NotNull(message = "informe o tipo: COMUM ou LOJISTA") TipoUsuarioEnum tipo,

		@NotBlank(message = "informe o nome") @Size(max = 120, message = "use até 120 caracteres") String nome,

		@NotBlank(message = "informe o documento") String documento,

		// Só confere o formato. Saber se o e-mail existe exigiria enviar uma mensagem de confirmação.
		@NotBlank(message = "informe o e-mail") @Size(max = 254, message = "use até 254 caracteres")
		@Email(regexp = ".+@.+\\..+", message = "e-mail inválido") String email,

		@NotBlank(message = "informe a senha") @Size(min = 8, message = "use pelo menos 8 caracteres") String senha) {

	/** Limpa ANTES de validar. Exemplo: {@code " Ana@Exemplo.com "} vira {@code "ana@exemplo.com"}. */
	public CadastroDeUsuarioDTO {
		nome = nome == null ? null : nome.strip();
		documento = documento == null ? null : DocumentoUtils.limpar(documento);
		email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
		// A senha fica como veio: um espaço no fim pode ser proposital.
	}

	/**
	 * O toString automático do record mostraria a senha e o CPF. Bastaria um {@code log.info("recebi {}", cadastro)}
	 * para eles ficarem gravados no arquivo de log.
	 */
	@Override
	public String toString() {
		return "CadastroDeUsuarioDTO[tipo=" + tipo + ", dados pessoais e senha ocultos]";
	}

}
