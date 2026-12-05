# Multi-stage build for StockLock Backend (Java 25 + Spring Boot 4.1.2)
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app

# Cache Maven dependencies before copying application source
COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn clean package -DskipTests -B

# Minimal Java 25 JRE runtime
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

# Run as non-root user
RUN addgroup -S stocklock && adduser -S stocklock -G stocklock

COPY --from=build /app/target/*.jar app.jar
RUN chown stocklock:stocklock app.jar

USER stocklock

# Render and other PaaS providers inject PORT dynamically (defaults to 8080 locally)
EXPOSE 8080

# Conservative JVM memory settings for 512 MB free-tier containers
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:MaxRAMPercentage=65.0", "-Xss512k", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
