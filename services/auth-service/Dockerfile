# syntax=docker/dockerfile:1
# Auth Service Dockerfile (Maven + Java 21 + Spring Boot 3.5.16)
# ============================================

# Stage 1: Build
# JAR_SOURCE=builder (default) compiles inside Docker; CI passes --target production with
# JAR_SOURCE=prebuilt to reuse the jar already produced by `mvn verify`.
ARG JAR_SOURCE=builder
FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /app

# Copy build descriptor and source, keeping dependencies in the shared BuildKit cache.
COPY pom.xml ./
COPY src/ src/
RUN --mount=type=cache,id=talentai-maven-m2,target=/root/.m2,sharing=locked \
    --mount=type=secret,id=mvn_settings,target=/tmp/mvn-settings.xml,required=false \
    sh -c 'SETTINGS=""; [ -f /tmp/mvn-settings.xml ] && SETTINGS="-s /tmp/mvn-settings.xml"; mvn clean package -DskipTests -B -ntp $SETTINGS -Daether.connector.basic.threads=2 -Daether.transport.http.retryHandler.count=5 -Daether.transport.http.retryHandler.interval=5000 -Daether.transport.http.retryHandler.intervalMax=30000 -Daether.transport.http.retryHandler.serviceUnavailable=429,502,503,504'

# Stage 1b: Prebuilt jar from the build context (CI only)
FROM scratch AS prebuilt
COPY target/*.jar /app/target/

# Stage 1c: Select jar origin (global ARG is allowed in FROM, not in COPY --from)
FROM ${JAR_SOURCE} AS jar-source

# Stage 2: Production Runtime
FROM eclipse-temurin:21-jre-alpine AS production

# Security: run as non-root user
RUN addgroup -g 1001 -S appgroup && \
    adduser -S appuser -u 1001 -G appgroup

WORKDIR /app

COPY --from=jar-source --chown=appuser:appgroup /app/target/*.jar app.jar

USER appuser

EXPOSE 3001

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD wget --no-verbose --tries=1 --spider http://localhost:3001/health || exit 1

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=50.0", "-XX:+ExitOnOutOfMemoryError", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
