FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace
COPY . .
RUN chmod +x gradlew
RUN ./gradlew :server:app:installDist --no-daemon

FROM build AS tests
CMD ["./gradlew", "test", ":server:app:integrationTest", "--no-daemon"]

FROM eclipse-temurin:21-jre-jammy AS runtime
RUN groupadd --system campus && useradd --system --gid campus --home /app campus
WORKDIR /app
COPY --from=build --chown=campus:campus /workspace/server/app/build/install/app/ ./
USER campus
EXPOSE 8080
ENTRYPOINT ["/app/bin/app"]
