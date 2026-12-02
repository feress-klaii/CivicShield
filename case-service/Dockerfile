# syntax=docker/dockerfile:1
# Build from the repository root:
#   docker build -f case-service/Dockerfile -t civicshield/case-service:dev .
# Tests are not run here: they need Docker (Testcontainers). Run them with mvn verify.

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml pom.xml
COPY contracts/soap contracts/soap
COPY contracts/grpc contracts/grpc
COPY case-service/pom.xml case-service/pom.xml
COPY case-service/src case-service/src
# The cache keeps downloaded dependencies between builds. It is not part of the image.
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -ntp -f case-service/pom.xml clean package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
# Run as an unprivileged user, not as root.
RUN useradd --system --uid 10001 appuser
COPY --from=build /workspace/case-service/target/case-service-*.jar app.jar
USER appuser
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "app.jar"]
