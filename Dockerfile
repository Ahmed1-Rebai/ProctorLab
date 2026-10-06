# syntax=docker/dockerfile:1
# Builds one Spring Boot service of the Maven project. The module is chosen with a build argument:
#   docker build --build-arg MODULE=platform-api -t proctorlab/platform-api .
# (docker compose --profile app up --build does this for every service.)

ARG MODULE=platform-api

FROM eclipse-temurin:25-jdk AS build
ARG MODULE
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY platform-contracts platform-contracts
COPY platform-api platform-api
COPY runner-node runner-node
COPY edge-gateway edge-gateway
# Environment templates, packed into the runner (and their starter files into the API).
COPY environments environments
# The Maven repository is kept in a BuildKit cache between builds. Tests run in CI and in Eclipse,
# not here (they need Docker for Testcontainers).
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw --batch-mode --quiet --projects "$MODULE" --also-make package -DskipTests \
 && cp "$MODULE"/target/"$MODULE"-*.jar /application.jar \
 && java -Djarmode=tools -jar /application.jar extract --destination /application
# The API checks identities and rooms with three ONNX models (about 75 MB): fetched now and checked against their SHA-256,
# so that the running API never needs the internet. Kept in a cache between builds. Other modules get an empty folder.
RUN --mount=type=cache,target=/models-cache \
    mkdir -p /models \
 && if [ "$MODULE" = "platform-api" ]; then \
      java -cp "/application/application.jar:/application/lib/*" com.proctorlab.platform.verification.DownloadModels /models-cache \
      && cp /models-cache/*.onnx /models/ && chmod 644 /models/*.onnx; \
    fi

FROM eclipse-temurin:25-jre
ARG MODULE
ENV SPRING_APPLICATION_NAME=${MODULE}
RUN useradd --system --uid 10001 --user-group proctorlab
WORKDIR /application
COPY --from=build /application ./
COPY --from=build /models /opt/proctorlab/models
USER proctorlab
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "application.jar"]
