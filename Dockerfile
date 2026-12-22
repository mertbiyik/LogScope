# syntax=docker/dockerfile:1

# ==============================================================================
# Stage 1: Build executable Spring Boot JAR with Maven dependency layer caching
# ==============================================================================
FROM maven:3.9.9-eclipse-temurin-17 AS build

WORKDIR /workspace

# Copy POM first so dependencies are cached unless pom.xml changes
COPY pom.xml ./
RUN mvn -B -ntp dependency:go-offline

COPY src ./src
RUN mvn -B -ntp clean package -DskipTests

# ==============================================================================
# Stage 2: Minimal non-root runtime image with container-aware JVM flags
# ==============================================================================
FROM eclipse-temurin:17-jre-alpine AS runtime

RUN apk add --no-cache curl \
    && addgroup -S logscope \
    && adduser -S logscope -G logscope

WORKDIR /app

COPY --from=build --chown=logscope:logscope /workspace/target/*.jar /app/app.jar

USER logscope

ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=40s --retries=5 \
    CMD curl -fsS http://localhost:8080/actuator/health/readiness || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
