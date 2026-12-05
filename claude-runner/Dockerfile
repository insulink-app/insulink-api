# Headless Claude Code for the api (docs/CLAUDE_RUNNER.md). The first stage
# fetches the CLI with the official installer; the final image keeps only its
# single binary, no curl, and runs as the unprivileged node user.
FROM node:24-slim AS install
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates
USER node
RUN curl -fsSL https://claude.ai/install.sh | bash \
  && cp -L /home/node/.local/bin/claude /home/node/claude

FROM node:24-slim
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates \
  && rm -rf /var/lib/apt/lists/*
COPY --from=install /home/node/claude /usr/local/bin/claude

# The CLI signs in through CLAUDE_CODE_OAUTH_TOKEN and the server checks
# CLAUDE_RUNNER_SECRET, both passed in by docker compose to this container.
# HOME and /tmp are tmpfs mounts on an otherwise read-only root filesystem.
ENV HOME=/home/node DISABLE_AUTOUPDATER=1 CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1

WORKDIR /app
COPY server.mjs cli.mjs ./
USER node

EXPOSE 8090

CMD ["node", "server.mjs"]
