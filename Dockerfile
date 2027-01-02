# Receita da imagem da API. Dois estágios: o primeiro compila, o segundo só roda.
# O que fica no primeiro (Maven, código-fonte) não vai para a imagem final.

# Bibliotecas do Maven já baixadas por alguém. Aqui, vazio: na sua máquina, o Maven baixa o que faltar.
# A esteira troca este estágio pela pasta dela, com --build-context (veja o job "imagem" no ci.yml).
FROM scratch AS bibliotecas

# ---------------------------------------------------------------- Estágio 1: compila
# A mesma versão do .mvn/wrapper: outra versão procura arquivos diferentes e voltaria a baixar da internet.
FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src

# Duas pastas emprestadas, que não entram na imagem:
#   type=cache  onde o Maven guarda o que baixa. Sobrevive entre um build e outro: o segundo não baixa quase nada.
#   type=bind   as "bibliotecas" lá de cima, só para leitura.
# repo.local.tail = "não achou na primeira? Procure nesta antes de ir à internet".
# Sem os testes: eles precisam de Docker, e aqui dentro não há. Quem testa é a esteira.
RUN --mount=type=cache,target=/root/.m2/repository \
    --mount=type=bind,from=bibliotecas,target=/bibliotecas \
    mvn -B -q package -DskipTests -Dmaven.repo.local.tail=/bibliotecas

# NOVIDADE em relação ao projeto 1: separa o .jar em pedaços.
#   dependencies  ~60 MB, muda raramente
#   application   alguns KB, muda todo dia
# Assim, trocar uma linha de código reenvia KB, e não o .jar inteiro.
RUN java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination partes

# ---------------------------------------------------------------- Estágio 2: roda
# jre = só o necessário para rodar Java, sem compilador.
# alpine = um Linux mínimo. Menos programas = menos falhas possíveis. Comparação de 02/01/2027, falhas graves com correção:
#   25-jre (Ubuntu)                11, cinco delas num programa que a carteira nem usa
#   25-jre-alpine                  15, mas todas em pacotes, e a linha do "apk upgrade" abaixo corrige
FROM eclipse-temurin:25-jre-alpine

# Etiquetas: dados sobre a imagem, que não mudam como ela roda. A "source" liga a imagem a este repositório no GitHub.
# A esteira acrescenta mais uma, "revision", com o commit exato de onde ela saiu.
LABEL org.opencontainers.image.title="carteira-api" \
      org.opencontainers.image.description="API da carteira digital (projeto de estudo, com dados fictícios)" \
      org.opencontainers.image.source="https://github.com/gabrielmartins7/projeto-4-carteira-digital"

# 1) Atualiza os pacotes: a imagem base sai de tempos em tempos, e as correções saem todo dia.
#    O Docker guarda o resultado desta linha. Na sua máquina, para buscar correções novas: docker build --no-cache .
#    Na esteira não precisa: a máquina é nova a cada vez.
# 2) Usuário comum: se alguém invadir a API, não vira administrador do container.
#    -S = de sistema, sem senha. -u 1001 = o número dele. -G app = o grupo.
RUN apk upgrade --no-cache \
    && addgroup -S app \
    && adduser -S -u 1001 -G app app
WORKDIR /app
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
