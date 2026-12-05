FROM eclipse-temurin:25-jdk

WORKDIR /api

# curl only for the compose healthcheck. Claude Code runs in its own
# container, claude-runner/ (docs/CLAUDE_RUNNER.md), not in this one.
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates \
  && rm -rf /var/lib/apt/lists/*

# The image is public on GHCR, so it holds no secrets: configurations/ (JWT
# keys, database credentials) and geo/ (GeoLite, not redistributable) are
# mounted at runtime by docker compose (docs/AUTO_DEPLOY.md).
COPY build/libs/*.jar api.jar

EXPOSE 8080

ENTRYPOINT ["java", "--enable-native-access=ALL-UNNAMED", "-jar", "api.jar"]