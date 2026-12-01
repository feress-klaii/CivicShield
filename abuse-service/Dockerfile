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

FROM eclipse-temurin:17-jre
WORKDIR /app
# Run as an unprivileged user, not as root.
RUN useradd --system --uid 10001 appuser
COPY --from=build /workspace/abuse-service/target/abuse-service-*.jar app.jar
USER appuser
EXPOSE 8086 9092
ENTRYPOINT ["java", "-jar", "app.jar"]
