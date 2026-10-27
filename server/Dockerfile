# The Buffer server as a Docker image.
#
# Build the jar first (outside Docker: the monorepo's Android module needs the Android SDK just to
# configure Gradle), then the image, from the repo root:
#   ./gradlew :server:bootJar
#   docker build -t buffer-server server
#
# Configuration comes from environment variables at run time; nothing secret is baked in:
#   SPRING_DATASOURCE_URL / _USERNAME / _PASSWORD   the PostgreSQL database
#   BUFFER_API_TOKEN                                the token the apps must send (required)
#   BUFFER_TIME_ZONE                                what "today" means, e.g. America/New_York
#   PORT                                            the port to listen on (default 8080)

# Stage 1: split the jar into layers, so rebuilding after a code change only replaces the small
# "application" layer and the dependencies layer is reused from cache
FROM eclipse-temurin:25-jre AS extract
WORKDIR /app
COPY build/libs/server.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# Stage 2: the image that actually runs; only a Java runtime and the layers, no build tools
FROM eclipse-temurin:25-jre
WORKDIR /app

# Run as an unprivileged user, not root
RUN groupadd --system buffer && useradd --system --gid buffer --no-create-home buffer

# Least to most often changed, so Docker's layer cache does the most good
COPY --from=extract /app/extracted/dependencies/ ./
COPY --from=extract /app/extracted/spring-boot-loader/ ./
COPY --from=extract /app/extracted/snapshot-dependencies/ ./
COPY --from=extract /app/extracted/application/ ./

USER buffer
EXPOSE 8080

# Java only takes 25% of the container's memory by default; let it use most of it
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
