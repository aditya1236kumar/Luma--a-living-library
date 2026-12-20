FROM eclipse-temurin:25-jdk-noble@sha256:0538ad255ad3893e3598b0b46f0314ae258481d483428c28f0ec3743602ac210 AS build
WORKDIR /build
# The wrapper checksum is for the ZIP, not its alternative tar distribution.
RUN apt-get update && apt-get install -y --no-install-recommends unzip && rm -rf /var/lib/apt/lists/*
COPY .mvn .mvn
COPY --chmod=755 mvnw mvnw
COPY pom.xml .
COPY src/main src/main
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -Dmaven.test.skip=true package && cp target/luma-api-*.jar /luma.jar

FROM eclipse-temurin:25-jre-noble@sha256:4d4dcd22a86e89648ddee73ca484ae307df38d26c33a7475fe0b0458d2da2c0e
WORKDIR /app
RUN mkdir -p /var/lib/luma/documents && chown -R 10001:10001 /var/lib/luma
COPY --from=build /luma.jar /app/luma.jar
ENV HOME=/var/lib/luma DOCUMENT_DIRECTORY=/var/lib/luma/documents SERVER_PORT=8081
USER 10001:10001
EXPOSE 8081
HEALTHCHECK --interval=15s --timeout=6s --start-period=120s --retries=4 CMD ["bash", "-ec", "exec 3<>/dev/tcp/127.0.0.1/8081; printf 'GET /actuator/health/readiness HTTP/1.0\\r\\nHost: localhost\\r\\n\\r\\n' >&3; read -rt 5 proto status rest <&3; test \"$status\" = 200"]
ENTRYPOINT ["java","-Duser.home=/var/lib/luma","-XX:MaxRAMPercentage=55","-XX:+ExitOnOutOfMemoryError","-jar","/app/luma.jar"]
