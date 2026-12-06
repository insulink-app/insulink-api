// Starts the headless Claude Code CLI for one run (docs/CLAUDE_RUNNER.md).
// Everything that limits the CLI is fixed here; a caller only chooses the
// prompt pieces, never a flag, a tool or a file.
import { spawn } from 'node:child_process';
import { tmpdir } from 'node:os';
import { userMessage } from './message.mjs';

const TIMEOUT_MS = 120_000;
const WEB_SEARCH = 'WebSearch';
const DISALLOWED_TOOLS = [
  'Bash', 'Edit', 'MultiEdit', 'Write', 'Read', 'NotebookEdit', 'Glob', 'Grep',
  'LS', 'WebFetch', 'Task', 'Agent', 'TodoWrite', 'KillShell', 'BashOutput',
].join(',');
const FIXED_ARGUMENTS = [
  '-p', '--input-format', 'stream-json', '--output-format', 'stream-json',
  '--verbose', '--include-partial-messages',
  `--disallowedTools=${DISALLOWED_TOOLS}`,
  '--strict-mcp-config', '--setting-sources', '', '--no-session-persistence',
  '--permission-mode', 'dontAsk', '--permission-prompts', 'none',
  '--disable-slash-commands',
];
const TEXT_FIELDS = {
  model: '--model',
  fallback_model: '--fallback-model',
  json_schema: '--json-schema',
  system_prompt: '--system-prompt',
};
// The only variables the CLI sees: no runner secret, nothing else inherited.
const PASSED_ENVIRONMENT = [
  'PATH', 'HOME', 'CLAUDE_CODE_OAUTH_TOKEN', 'ANTHROPIC_API_KEY',
  'DISABLE_AUTOUPDATER', 'CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC',
];

/**
 * WebSearch only for a request with "web_search": true, else no tool at all
 * (the CLI still adds StructuredOutput for --json-schema).
 */
function toolArguments(request) {
  if (request.web_search === true) {
    return ['--tools', WEB_SEARCH, '--allowedTools', WEB_SEARCH];
  }
  return ['--tools', ''];
}

/**
 * The CLI arguments and the stdin message for a run request, or null when a
 * field is missing or the message is not a plain user message. Each value is
 * glued to its flag with "=", so a value starting with "--" stays a value.
 */
export function cliRun(request) {
  const fields = Object.entries(TEXT_FIELDS);
  const message = userMessage(request.message);
  if (message === null || !fields.every(([field]) => typeof request[field] === 'string')) {
    return null;
  }
  const cliArgs = fields.map(([field, flag]) => `${flag}=${request[field]}`);
  return { cliArgs: [...FIXED_ARGUMENTS, ...toolArguments(request), ...cliArgs], message };
}

function cliEnvironment() {
  return Object.fromEntries(PASSED_ENVIRONMENT
    .filter((name) => process.env[name] !== undefined)
    .map((name) => [name, process.env[name]]));
}

/** Kills the CLI and everything it started, its own process group. */
function killGroup(cli) {
  try {
    process.kill(-cli.pid, 'SIGKILL');
  } catch {
    cli.kill('SIGKILL');
  }
}

/**
 * Starts the CLI in a process group of its own, writes the message to its
 * stdin and pipes stdout into the response. The group is killed when the
 * caller hangs up or the timeout passes; onEnd runs once either way.
 */
export function runCli({ cliArgs, message }, response, onEnd) {
  response.writeHead(200, { 'Content-Type': 'application/x-ndjson' });
  response.flushHeaders();
  const cli = spawn('claude', cliArgs, {
    cwd: tmpdir(), env: cliEnvironment(), stdio: ['pipe', 'pipe', 'ignore'], detached: true,
  });
  const timer = setTimeout(() => killGroup(cli), TIMEOUT_MS);
  cli.on('close', () => clearTimeout(timer));
  cli.on('error', (error) => {
    console.error(`claude did not start: ${error.message}`);
    response.end();
  });
  response.on('close', () => {
    killGroup(cli);
    onEnd();
  });
  cli.stdin.on('error', () => killGroup(cli));
  cli.stdin.end(`${JSON.stringify(message)}\n`);
  cli.stdout.pipe(response);
}
