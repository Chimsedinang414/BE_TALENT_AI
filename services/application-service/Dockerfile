FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system app && useradd --system --gid app app
COPY target/application-service-0.0.1-SNAPSHOT.jar app.jar
USER app
EXPOSE 3005
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
