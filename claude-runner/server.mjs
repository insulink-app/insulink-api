// Runs the headless Claude Code CLI for the api, so the CLI and its sign-in
// token live in this container and not in the api's (docs/CLAUDE_RUNNER.md).
//
// POST /run takes {model, fallback_model, json_schema, system_prompt, message}
// and streams the CLI's stream-json stdout back while it runs. The flags that
// limit the CLI (web search as its only tool, no settings, no MCP, no saved
// session) are fixed here: a caller can choose the prompt, never the tools.
// Hanging up kills the CLI; so does the timeout. GET /health answers 200.
import { createServer } from 'node:http';
import { spawn } from 'node:child_process';
import { tmpdir } from 'node:os';

const PORT = 8090;
const MAX_BODY_BYTES = 8 * 1024 * 1024;
const TIMEOUT_MS = 120_000;
const WEB_SEARCH = 'WebSearch';
const FIXED_ARGUMENTS = [
  '-p', '--input-format', 'stream-json', '--output-format', 'stream-json',
  '--verbose', '--include-partial-messages',
  '--tools', WEB_SEARCH, '--allowedTools', WEB_SEARCH,
  '--strict-mcp-config', '--setting-sources', '', '--no-session-persistence',
];
const TEXT_FIELDS = {
  model: '--model',
  fallback_model: '--fallback-model',
  json_schema: '--json-schema',
  system_prompt: '--system-prompt',
};

/**
 * The CLI arguments for a request, or null when a field is missing. Each value
 * is glued to its flag with "=", so a value starting with "--" stays a value.
 */
function cliArguments(request) {
  const fields = Object.entries(TEXT_FIELDS);
  const complete = fields.every(([field]) => typeof request[field] === 'string')
    && typeof request.message === 'object' && request.message !== null;
  if (!complete) {
    return null;
  }
  return [...FIXED_ARGUMENTS, ...fields.map(([field, flag]) => `${flag}=${request[field]}`)];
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
 * Starts the CLI, writes the message to its stdin and pipes stdout into the
 * response. The CLI is killed when the caller hangs up or the timeout passes.
 */
function runCli(cliArgs, message, response) {
  response.writeHead(200, { 'Content-Type': 'application/x-ndjson' });
  response.flushHeaders();
  const cli = spawn('claude', cliArgs, { cwd: tmpdir(), stdio: ['pipe', 'pipe', 'ignore'] });
  const timer = setTimeout(() => cli.kill('SIGKILL'), TIMEOUT_MS);
  cli.on('exit', () => clearTimeout(timer));
  cli.on('error', (error) => {
    console.error(`claude did not start: ${error.message}`);
    response.end();
  });
  response.on('close', () => cli.kill('SIGKILL'));
  cli.stdin.on('error', () => cli.kill('SIGKILL'));
  cli.stdin.end(`${JSON.stringify(message)}\n`);
  cli.stdout.pipe(response);
}

/** Validates a run request and hands it to the CLI, or answers 400/413. */
async function handleRun(request, response) {
  const body = await readBody(request, response);
  if (body === null) {
    return;
  }
  const runRequest = parseObject(body);
  const cliArgs = runRequest === null ? null : cliArguments(runRequest);
  if (cliArgs === null) {
    response.writeHead(400).end();
    return;
  }
  runCli(cliArgs, runRequest.message, response);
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
server.listen(PORT, () => console.log(`claude-runner listening on ${PORT}`));
