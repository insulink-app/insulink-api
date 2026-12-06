# Headless Claude Code for the api (docs/CLAUDE_RUNNER.md). The first stage
# fetches the CLI with the official installer; the final image keeps only its
# single binary, no curl, and runs as the unprivileged node user. The base
# image is pinned by digest (Dependabot moves it). The CLI comes from the
# installer's "stable" channel, which the installer checks against its SHA-256
# manifest; --build-arg CLAUDE_CODE_VERSION=x.y.z pins an exact release.
FROM node:24-slim@sha256:f3690d9da7fcdea20facb2f14f08cbd0f6e442164d8b4bae44f11e850597b48f AS install
ARG CLAUDE_CODE_VERSION=stable
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates
USER node
RUN curl -fsSL https://claude.ai/install.sh | bash -s "$CLAUDE_CODE_VERSION" \
  && cp -L /home/node/.local/bin/claude /home/node/claude

FROM node:24-slim@sha256:f3690d9da7fcdea20facb2f14f08cbd0f6e442164d8b4bae44f11e850597b48f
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
