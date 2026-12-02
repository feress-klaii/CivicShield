# Build from the repository root (the module needs the parent pom and the contracts):
#   docker build -f report-service/Dockerfile -t civicshield/report-service .
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml pom.xml
COPY contracts contracts
COPY report-service/pom.xml report-service/pom.xml
COPY report-service/src report-service/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -f report-service/pom.xml -DskipTests package

FROM eclipse-temurin:17-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /build/report-service/target/report-service-*.jar app.jar
USER app
EXPOSE 8082
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=5 \
    CMD wget -qO- http://localhost:8082/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]