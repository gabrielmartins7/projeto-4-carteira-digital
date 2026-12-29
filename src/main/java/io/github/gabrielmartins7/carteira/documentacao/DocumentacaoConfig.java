package io.github.gabrielmartins7.carteira.documentacao;

import java.util.List;
import java.util.Map;
import java.util.Set;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * A documentação da API, no padrão OpenAPI. A biblioteca (springdoc) lê os controllers e os DTOs; aqui entra o que ela
 * não consegue adivinhar.
 * <pre>
 * http://localhost:8080/swagger-ui.html   página para ler e testar cada chamada
 * http://localhost:8080/v3/api-docs       o mesmo em JSON, para programas
 * </pre>
 * Nos controllers, {@code @SecurityRequirements} vazio marca o que é público, e {@code @ApiResponse} conta cada resposta.
 */
@Configuration
class DocumentacaoConfig {

	private static final String TOKEN = "token";

	private static final String ERRO = "Erro";

	@Bean
	OpenAPI documentacao() {
		return new OpenAPI()
				.info(new Info().title("Carteira digital").version("1").description("""
						Transferências sem perder nem duplicar dinheiro. Projeto de estudo, com dados fictícios.

						Entre em `POST /login`, clique em **Authorize** e cole o `token`. Ele vale 15 minutos; depois, use \
						`POST /login/renovar`."""))
				.servers(List.of(new Server().url("/"))) // o mesmo endereço de onde a página foi aberta
				.components(new Components()
						.addSecuritySchemes(TOKEN,
								new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"))
						.addSchemas(ERRO, erro()))
				.addSecurityItem(new SecurityRequirement().addList(TOKEN)); // vale para tudo o que não for marcado
	}

	/** Roda uma vez para cada chamada da API. */
	@Bean
	OperationCustomizer respostasComuns() {
		return (operacao, metodo) -> {
			if (!metodo.hasMethodAnnotation(SecurityRequirements.class)) {
				operacao.getResponses().addApiResponse("401", new ApiResponse().description("Sem token, ou ele venceu"));
			}
			// Todo erro (4xx e 5xx) tem o mesmo formato. Sem isto, seria preciso repetir em cada método.
			operacao.getResponses().forEach((status, resposta) -> {
				if (status.startsWith("4") || status.startsWith("5")) {
					resposta.setContent(new Content().addMediaType("application/problem+json",
							new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + ERRO))));
				}
			});
			return operacao;
		};
	}

	/** O Problem Details do {@code ErroHandler}. Exemplo: {@code { "status": 400, "detail": "Dados inválidos", ... }}. */
	private static Schema<?> erro() {
		return new Schema<>().type("object").types(Set.of("object")).properties(Map.of(
				"status", campo("integer", "O mesmo número do HTTP"),
				"title", campo("string", "O nome do status, em inglês"),
				"detail", campo("string", "O motivo, pronto para mostrar na tela"),
				"instance", campo("string", "O endereço chamado"),
				"erros", campo("object", "Só em alguns erros: o problema de cada campo")
						.additionalProperties(campo("string", null))));
	}

	private static Schema<?> campo(String tipo, String descricao) {
		return new Schema<>().type(tipo).types(Set.of(tipo)).description(descricao);
	}

}
