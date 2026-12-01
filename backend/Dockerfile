# Build multi-stage del backend Shoppi.
# Contexto de build: backend/ (ver deploy/docker-compose.yml).

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN addgroup -S shoppi && adduser -S shoppi -G shoppi
COPY --from=build /app/target/*.jar app.jar
USER shoppi
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
