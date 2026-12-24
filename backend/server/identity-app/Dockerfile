# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace
COPY . .
RUN chmod +x gradlew
RUN --mount=type=cache,target=/root/.gradle,sharing=locked ./gradlew :server:identity-app:installDist --no-daemon

FROM eclipse-temurin:21-jre-jammy AS runtime
RUN groupadd --system campus && useradd --system --gid campus --home /app campus
WORKDIR /app
COPY --from=build --chown=campus:campus /workspace/server/identity-app/build/install/identity-app/ ./
USER campus
EXPOSE 9090
ENTRYPOINT ["/app/bin/identity-app"]
