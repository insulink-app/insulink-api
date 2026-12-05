FROM node:24-slim

# Headless Claude Code for the api's meal photo estimate (docs/CLAUDE_RUNNER.md).
# It signs in through CLAUDE_CODE_OAUTH_TOKEN, passed in by docker compose to
# this container only. Installed for and run as the unprivileged node user.
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates \
  && rm -rf /var/lib/apt/lists/*

USER node
RUN curl -fsSL https://claude.ai/install.sh | bash
ENV PATH="/home/node/.local/bin:${PATH}" DISABLE_AUTOUPDATER=1

WORKDIR /app
COPY server.mjs .

EXPOSE 8090

CMD ["node", "server.mjs"]
