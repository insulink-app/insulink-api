# Headless Claude Code for the api (docs/CLAUDE_RUNNER.md). The first stage
# fetches the CLI with the official installer; the final image keeps only its
# single binary, no curl, and runs as the unprivileged node user. The base
# image is pinned by digest (Dependabot moves it). The CLI comes from the
# installer's "latest" channel, which the installer checks against its SHA-256
# manifest: the CLI resolves the "opus" and "sonnet" aliases the api asks for,
# and "stable" trails by several releases, so it keeps answering with the Opus
# before for that long. --build-arg CLAUDE_CODE_VERSION=x.y.z pins an exact
# release when a new one breaks the runner.
FROM node:26-slim@sha256:a74d637856659a6f5bb7e8e815a0c9c0be1901711ae0d0279c1e8a53e8d0c27e AS install
ARG CLAUDE_CODE_VERSION=latest
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates
USER node
RUN curl -fsSL https://claude.ai/install.sh | bash -s "$CLAUDE_CODE_VERSION" \
  && cp -L /home/node/.local/bin/claude /home/node/claude

FROM node:26-slim@sha256:a74d637856659a6f5bb7e8e815a0c9c0be1901711ae0d0279c1e8a53e8d0c27e
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates \
  && rm -rf /var/lib/apt/lists/*
COPY --from=install /home/node/claude /usr/local/bin/claude

# The CLI signs in through CLAUDE_CODE_OAUTH_TOKEN and the server checks
# CLAUDE_RUNNER_SECRET, both passed in by docker compose to this container.
# HOME and /tmp are tmpfs mounts on an otherwise read-only root filesystem.
ENV HOME=/home/node DISABLE_AUTOUPDATER=1 CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1

WORKDIR /app
COPY server.mjs cli.mjs message.mjs ./
USER node

EXPOSE 8090

CMD ["node", "server.mjs"]
