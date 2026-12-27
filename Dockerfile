# Receita da imagem da API. Dois estágios: o primeiro compila, o segundo só roda.
# O que fica no primeiro (Maven, código-fonte) não vai para a imagem final.

# ---------------------------------------------------------------- Estágio 1: compila
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app

# Só o pom.xml primeiro. Cada linha vira uma camada em cache: enquanto o pom não mudar,
# o Docker pula o download das bibliotecas, mesmo que o código mude.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

# Sem os testes: eles precisam de Docker, e aqui dentro não há. Quem testa é a esteira.
COPY src ./src
RUN mvn -B -q package -DskipTests

# NOVIDADE em relação ao projeto 1: separa o .jar em pedaços.
#   dependencies  ~60 MB, muda raramente
#   application   alguns KB, muda todo dia
# Assim, trocar uma linha de código reenvia KB, e não o .jar inteiro.
RUN java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination partes

# ---------------------------------------------------------------- Estágio 2: roda
# jre = só o necessário para rodar Java, sem compilador.
FROM eclipse-temurin:25-jre
WORKDIR /app

# Usuário comum: se alguém invadir a API, não vira administrador do container.
RUN useradd --system --uid 1001 app
USER app

# Do que menos muda para o que mais muda. Quando uma camada muda, as de baixo são refeitas.
COPY --from=build /app/partes/dependencies/ ./
COPY --from=build /app/partes/spring-boot-loader/ ./
COPY --from=build /app/partes/snapshot-dependencies/ ./
COPY --from=build /app/partes/application/ ./

# Só documenta a porta. Quem a publica é o compose.yaml.
EXPOSE 8080

# Formato de lista: o Java recebe direto o aviso de desligar (docker stop) e termina o que está fazendo.
# MaxRAMPercentage: usa até 75% da memória dada ao container; o padrão seria 25%.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "org.springframework.boot.loader.launch.JarLauncher"]