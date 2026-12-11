# syntax=docker/dockerfile:1
# Profile Service Dockerfile (Maven + Java 21 + Spring Boot)
# ============================================

# Stage 1: Build
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace/services/profile-service

# Copy shared protos, pom.xml, and source; keep dependencies in the shared BuildKit cache.
COPY shared/proto/ /workspace/shared/proto/
COPY services/profile-service/pom.xml ./
COPY services/profile-service/src/ src/
RUN --mount=type=cache,id=talentai-maven-m2,target=/root/.m2,sharing=locked \
    --mount=type=secret,id=mvn_settings,target=/tmp/mvn-settings.xml,required=false \
    sh -c 'SETTINGS=""; [ -f /tmp/mvn-settings.xml ] && SETTINGS="-s /tmp/mvn-settings.xml"; mvn clean package -DskipTests -B -ntp $SETTINGS -Daether.connector.basic.threads=2 -Daether.transport.http.retryHandler.count=5 -Daether.transport.http.retryHandler.interval=5000 -Daether.transport.http.retryHandler.intervalMax=30000 -Daether.transport.http.retryHandler.serviceUnavailable=429,502,503,504'

# Stage 2: Production Runtime
FROM eclipse-temurin:21-jre-alpine AS production

# Security: run as non-root user
RUN addgroup -g 1001 -S appgroup && \
    adduser -S appuser -u 1001 -G appgroup

WORKDIR /app

COPY --from=builder --chown=appuser:appgroup /workspace/services/profile-service/target/*.jar app.jar

USER appuser

EXPOSE 3002 50052

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD wget --no-verbose --tries=1 --spider http://localhost:3002/actuator/health || exit 1

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
