# Build from the repository root (the module needs the parent pom and the contracts):
#   docker build -f municipal-legacy-sim/Dockerfile -t civicshield/municipal-legacy-sim .
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml pom.xml
COPY contracts contracts
COPY municipal-legacy-sim/pom.xml municipal-legacy-sim/pom.xml
COPY municipal-legacy-sim/src municipal-legacy-sim/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -f municipal-legacy-sim/pom.xml -DskipTests package

FROM eclipse-temurin:17-jre-alpine
RUN addgroup -S app && adduser -S app -G app && mkdir /data && chown app:app /data
WORKDIR /app
COPY --from=build /build/municipal-legacy-sim/target/municipal-legacy-sim-*.jar app.jar
USER app
ENV LEGACY_DB_PATH=/data/legacy
VOLUME /data
EXPOSE 8085
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=5 \
    CMD wget -qO- http://localhost:8085/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]