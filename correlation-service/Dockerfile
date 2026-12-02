# Build from the repository root (the module needs the parent pom and the contracts):
#   docker build -f correlation-service/Dockerfile -t civicshield/correlation-service .
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml pom.xml
COPY contracts contracts
COPY correlation-service/pom.xml correlation-service/pom.xml
COPY correlation-service/src correlation-service/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -f correlation-service/pom.xml -DskipTests package

FROM eclipse-temurin:17-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /build/correlation-service/target/correlation-service-*.jar app.jar
USER app
EXPOSE 9090 8084
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=5 \
    CMD wget -qO- http://localhost:8084/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]