# syntax=docker/dockerfile:1
# Chat Service Dockerfile (Maven + Java 21 Virtual Threads + Spring Boot)
# =======================================================================

ARG JAR_SOURCE=builder
FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /app

COPY pom.xml ./
COPY src/ src/
RUN --mount=type=cache,id=talentai-maven-m2,target=/root/.m2,sharing=locked \
    --mount=type=secret,id=mvn_settings,target=/tmp/mvn-settings.xml,required=false \
    sh -c 'SETTINGS=""; [ -f /tmp/mvn-settings.xml ] && SETTINGS="-s /tmp/mvn-settings.xml"; mvn clean package -DskipTests -B -ntp $SETTINGS -Daether.connector.basic.threads=2 -Daether.transport.http.retryHandler.count=5 -Daether.transport.http.retryHandler.interval=5000 -Daether.transport.http.retryHandler.intervalMax=30000 -Daether.transport.http.retryHandler.serviceUnavailable=429,502,503,504'

FROM scratch AS prebuilt
COPY target/*.jar /app/target/

FROM ${JAR_SOURCE} AS jar-source

FROM eclipse-temurin:21-jre-alpine AS production

RUN addgroup -g 1001 -S appgroup && \
    adduser -S appuser -u 1001 -G appgroup

WORKDIR /app
COPY --from=jar-source --chown=appuser:appgroup /app/target/*.jar app.jar

USER appuser

EXPOSE 3010

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD wget --no-verbose --tries=1 --spider http://localhost:3010/health || exit 1

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=50.0", "-XX:+ExitOnOutOfMemoryError", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
