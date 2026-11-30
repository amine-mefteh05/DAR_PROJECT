# syntax=docker/dockerfile:1
# RESQNET Java services (coordination server and field-unit simulator).
# Build context: repository root. One build stage, one runtime target per service:
#   docker build -f deploy/java-services.Dockerfile --target server    -t resqnet/server .
#   docker build -f deploy/java-services.Dockerfile --target field-sim -t resqnet/field-sim .

FROM maven:3.10.2-eclipse-temurin-21 AS build
WORKDIR /build
# Module descriptors first: dependency resolution stays cached while sources change.
COPY pom.xml .
COPY idl idl
COPY resqnet-common/pom.xml resqnet-common/
COPY resqnet-server/pom.xml resqnet-server/
COPY resqnet-field-sim/pom.xml resqnet-field-sim/
COPY resqnet-console/pom.xml resqnet-console/
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl resqnet-server,resqnet-field-sim -am dependency:go-offline -DskipTests || true
COPY resqnet-common/src resqnet-common/src
COPY resqnet-server/src resqnet-server/src
COPY resqnet-field-sim/src resqnet-field-sim/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl resqnet-server,resqnet-field-sim -am -DskipTests -DskipITs package

FROM eclipse-temurin:21-jre-noble AS server
WORKDIR /opt/resqnet
COPY --from=build /build/resqnet-server/target/resqnet-server.jar app.jar
# RMI registry, RMI remote objects (fixed port), UDP heartbeats
EXPOSE 1099 1100 9876/udp
# Real RMI call (JNDI lookup + AuthService.serverInfo) as health check
HEALTHCHECK --interval=10s --timeout=8s --start-period=40s --retries=6 \
  CMD ["java", "-cp", "app.jar", "com.resqnet.server.HealthCheck"]
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "app.jar"]

FROM eclipse-temurin:21-jre-noble AS field-sim
WORKDIR /opt/resqnet
COPY --from=build /build/resqnet-field-sim/target/resqnet-field-sim.jar app.jar
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-jar", "app.jar"]
