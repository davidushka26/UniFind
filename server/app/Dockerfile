# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace
COPY . .
RUN chmod +x gradlew
RUN --mount=type=cache,target=/root/.gradle,sharing=locked ./gradlew :server:app:installDist --no-daemon

FROM build AS tests
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    ./gradlew ktlintCheck test --no-daemon \
    && mkdir -p /opt/gradle/caches /opt/gradle/wrapper \
    && cp -a /root/.gradle/caches/modules-2 /opt/gradle/caches/ \
    && cp -a /root/.gradle/wrapper/dists /opt/gradle/wrapper/ \
    && find /opt/gradle -type f \( -name '*.lock' -o -name '*.lck' -o -name 'gc.properties' \) -delete
ENV GRADLE_USER_HOME=/opt/gradle
CMD ["./gradlew", "--offline", "--no-daemon", "--rerun-tasks", "ktlintCheck", "test", ":server:app:integrationTest"]

FROM eclipse-temurin:21-jre-jammy AS runtime
RUN groupadd --system campus && useradd --system --gid campus --home /app campus
WORKDIR /app
COPY --from=build --chown=campus:campus /workspace/server/app/build/install/app/ ./
USER campus
EXPOSE 8080
ENTRYPOINT ["/app/bin/app"]
