# Build from the repository root (the module needs the parent pom and the contracts):
#   docker build -f api-gateway/Dockerfile -t civicshield/api-gateway .
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml pom.xml
COPY contracts contracts
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY api-gateway/src api-gateway/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -f api-gateway/pom.xml -DskipTests package

FROM eclipse-temurin:17-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /build/api-gateway/target/api-gateway-*.jar app.jar
USER app
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=5 \
    CMD wget -qO- http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]