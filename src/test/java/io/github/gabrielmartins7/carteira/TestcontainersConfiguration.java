package io.github.gabrielmartins7.carteira;

import io.github.gabrielmartins7.carteira.autorizador.AutorizadorFalsoConfig;
import io.github.gabrielmartins7.carteira.notificacao.NotificadorFalsoConfig;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Sobe um PostgreSQL de verdade, num container descartável, para os testes de integração.
 *
 * <p><b>Por que não usar o H2 (banco em memória)?</b> Neste projeto, o que mais importa é o que acontece
 * quando duas transações disputam a mesma linha. Isso muda de banco para banco. Um teste de concorrência
 * verde no H2 não prova nada sobre o PostgreSQL.
 *
 * <p>Traz junto o autorizador e o serviço de avisos falsos: quem usa esta configuração nunca chama a internet.
 *
 * <p>A porta é sorteada a cada execução, então não há conflito com o seu banco, na 5433.
 */
@Import({AutorizadorFalsoConfig.class, NotificadorFalsoConfig.class})
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	/**
	 * {@code @ServiceConnection} lê endereço, usuário e senha do container e configura o DataSource.
	 * Sem ela, seria preciso preencher {@code spring.datasource.url} na mão com a porta sorteada.
	 */
	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:18")); // a mesma do compose.yaml
	}

}
