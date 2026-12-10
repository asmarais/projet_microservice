# syntax=docker/dockerfile:1
# Independent Maven project: build context is the product-service directory.
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre
# curl is installed so Compose can probe the Actuator health endpoint.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=builder /workspace/target/product-service-0.0.1-SNAPSHOT.jar /app/app.jar
EXPOSE 8082 9082
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
