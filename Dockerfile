# syntax=docker/dockerfile:1

# Build stage: JDK 27 with Maven copied from the official Maven image. Maven is a
# Java application, so the 3.9 distribution runs unchanged on JDK 27; using the
# Temurin JDK 27 image is what matters for the compiler release.
FROM maven:3.9-eclipse-temurin-21 AS maven-distribution

FROM eclipse-temurin:27-jdk AS build
COPY --from=maven-distribution /usr/share/maven /opt/maven
ENV PATH=/opt/maven/bin:$PATH
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -ntp -q -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -B -ntp -q -DskipTests package

# Runtime stage: JRE only, unprivileged user, healthcheck on the readiness probe.
FROM eclipse-temurin:27-jre AS runtime

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system cairn \
    && useradd --system --gid cairn --home-dir /app --shell /usr/sbin/nologin cairn

WORKDIR /app
COPY --from=build /workspace/target/cairn-*.jar /app/cairn.jar

ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError" \
    CAIRN_LOG_FORMAT=ecs

USER cairn
EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=3s --start-period=45s --retries=5 \
    CMD curl -fsS http://127.0.0.1:8080/actuator/health/readiness || exit 1

ENTRYPOINT ["java", "-jar", "/app/cairn.jar"]
