# Образ сервера летописи для Render.
# Собирается из корня репозитория: docker build -f server/Dockerfile .
#
# Две стадии: в первой есть JDK и Maven, там собираем jar; во вторую (итоговую) кладём только
# JRE и готовый jar. Итоговый образ меньше и не содержит исходников и инструментов сборки.

# ---------- сборка ----------
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src

# Сначала только файлы сборки: пока они не меняются, Docker берёт скачанные зависимости из кэша
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY core/pom.xml core/
COPY generator/pom.xml generator/
COPY server/pom.xml server/
RUN chmod +x mvnw && ./mvnw -B -q -pl server -am dependency:go-offline -DexcludeArtifactIds=core || true

# Теперь исходники. Тесты здесь не гоняем: их прогоняет GitHub Actions (server.yml) на каждый пуш
COPY core core
COPY server server
RUN ./mvnw -B -q -pl server -am package -DskipTests

# ---------- запуск ----------
FROM eclipse-temurin:25-jre
WORKDIR /app

# Не от root: если в сервере найдётся дыра, у взломщика будет минимум прав
RUN useradd --system --uid 10001 letopisets
USER letopisets

COPY --from=build /src/server/target/server.jar app.jar

# Бесплатный Render даёт 512 МБ: Java занимает не больше 75% памяти контейнера,
# Serial GC — самый экономный сборщик мусора для одного ядра
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
EXPOSE 8080
# Порт Render передаёт в переменной PORT — её читает application.yml (server.port)
ENTRYPOINT ["java", "-jar", "app.jar"]
