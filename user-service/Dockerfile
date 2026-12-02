# syntax=docker/dockerfile:1
# Build from the repository root:
#   docker build -f user-service/Dockerfile -t civicshield/user-service:dev .
# Tests are not run here: they need Docker (Testcontainers). Run them with mvn verify.

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY user-service/pom.xml user-service/pom.xml
COPY user-service/src user-service/src
# The cache keeps downloaded dependencies between builds. It is not part of the image.
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -ntp -f user-service/pom.xml clean package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
# Run as an unprivileged user, not as root.
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
COPY --from=build /workspace/user-service/target/user-service-*.jar app.jar
USER app
EXPOSE 8081
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=5 \
    CMD wget -qO- http://localhost:8081/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
