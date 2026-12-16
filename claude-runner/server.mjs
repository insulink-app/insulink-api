// Runs the headless Claude Code CLI for the api, so the CLI and its sign-in
// token live in this container and not in the api's (docs/CLAUDE_RUNNER.md).
//
// POST /run takes {model, fallback_model, json_schema, system_prompt, message}
// with "Authorization: Bearer <CLAUDE_RUNNER_SECRET>" and streams the CLI's
// stream-json stdout back while it runs (cli.mjs). Without a secret configured
// every run is refused. GET /health answers 200.
import { createServer } from 'node:http';
import { createHash, timingSafeEqual } from 'node:crypto';
import { cliRun, runCli } from './cli.mjs';

const PORT = 8090;
const MAX_BODY_BYTES = 20 * 1024 * 1024;
const MINIMUM_SECRET_LENGTH = 32;
/** The api's estimate runs three at once, plus one chat, review or check. */
const MAXIMUM_RUNNING = 4;
const SECRET = process.env.CLAUDE_RUNNER_SECRET ?? '';
let running = 0;

function digest(text) {
  return createHash('sha256').update(text).digest();
}

/** Whether the request carries the shared secret; always false without one. */
function authorized(request) {
  if (SECRET.length < MINIMUM_SECRET_LENGTH) {
    return false;
  }
  const header = request.headers.authorization ?? '';
  return timingSafeEqual(digest(header), digest(`Bearer ${SECRET}`));
}

/** Reads the whole body, or answers 413 and returns null once it is too big. */
async function readBody(request, response) {
  const chunks = [];
  let size = 0;
  for await (const chunk of request) {
    size += chunk.length;
    if (size > MAX_BODY_BYTES) {
      response.writeHead(413).end();
      request.destroy();
      return null;
    }
    chunks.push(chunk);
  }
  return Buffer.concat(chunks).toString('utf8');
}

/** The parsed JSON object, or null for anything that is not one. */
function parseObject(text) {
  try {
    const parsed = JSON.parse(text);
    return typeof parsed === 'object' && parsed !== null ? parsed : null;
  } catch {
    return null;
  }
}

/**
 * Checks the secret, validates the run request and hands it to the CLI, unless
 * MAXIMUM_RUNNING runs are going already.
 */
async function handleRun(request, response) {
  if (!authorized(request)) {
    response.writeHead(401).end();
    request.destroy();
    return;
  }
  const body = await readBody(request, response);
  if (body === null) {
    return;
  }
  const runRequest = parseObject(body);
  const run = runRequest === null ? null : cliRun(runRequest);
  if (run === null) {
    response.writeHead(400).end();
    return;
  }
  if (running >= MAXIMUM_RUNNING) {
    response.writeHead(503).end();
    return;
  }
  running += 1;
  runCli(run, response, () => {
    running -= 1;
  });
}

const server = createServer((request, response) => {
  if (request.method === 'POST' && request.url === '/run') {
    handleRun(request, response).catch(() => response.destroy());
    return;
  }
  if (request.method === 'GET' && request.url === '/health') {
    response.writeHead(200).end('ok');
    return;
  }
  response.writeHead(404).end();
});
if (SECRET.length < MINIMUM_SECRET_LENGTH) {
  console.error(`CLAUDE_RUNNER_SECRET is missing or shorter than ${MINIMUM_SECRET_LENGTH} characters; every run is refused`);
}
server.listen(PORT, () => console.log(`claude-runner listening on ${PORT}`));
