# syntax=docker/dockerfile:1
# Build from the repository root:
#   docker build -f abuse-service/Dockerfile -t civicshield/abuse-service:dev .
# Tests are not run here: they need Docker (Testcontainers). Run them with mvn verify.

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY contracts/grpc contracts/grpc
COPY abuse-service/pom.xml abuse-service/pom.xml
COPY abuse-service/src abuse-service/src
# The cache keeps downloaded dependencies between builds. It is not part of the image.
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -ntp -f abuse-service/pom.xml clean package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
# Run as an unprivileged user, not as root.
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
COPY --from=build /workspace/abuse-service/target/abuse-service-*.jar app.jar
USER app
EXPOSE 8086 9092
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=5 \
    CMD wget -qO- http://localhost:8086/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
