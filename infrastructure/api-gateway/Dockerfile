# syntax=docker/dockerfile:1
# Build context: infrastructure/api-gateway.
# The parent POM lives one level up, so Compose supplies it as the named
# context "infra-parent" (see docker-compose.yml: additional_contexts).
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
COPY --from=infra-parent /pom.xml /workspace/pom.xml
COPY pom.xml /workspace/api-gateway/pom.xml
COPY src /workspace/api-gateway/src
RUN mvn -B -f /workspace/api-gateway/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre
# curl is installed so Compose can probe the Actuator health endpoint.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=builder /workspace/api-gateway/target/api-gateway-0.0.1-SNAPSHOT.jar /app/app.jar
EXPOSE 8080 9080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
