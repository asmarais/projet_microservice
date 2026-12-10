# syntax=docker/dockerfile:1
# Build context: infrastructure/discovery-server.
# The parent POM lives one level up, so Compose supplies it as the named
# context "infra-parent" (see docker-compose.yml: additional_contexts).
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
COPY --from=infra-parent /pom.xml /workspace/pom.xml
COPY pom.xml /workspace/discovery-server/pom.xml
COPY src /workspace/discovery-server/src
RUN mvn -B -f /workspace/discovery-server/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre
# curl is installed so Compose can probe the Actuator health endpoint.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=builder /workspace/discovery-server/target/discovery-server-0.0.1-SNAPSHOT.jar /app/app.jar
EXPOSE 8761 9081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
