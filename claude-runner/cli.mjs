// Starts the headless Claude Code CLI for one run (docs/CLAUDE_RUNNER.md).
// Everything that limits the CLI is fixed here; a caller only chooses the
// prompt pieces, never a flag, a tool or a file.
import { spawn } from 'node:child_process';
import { tmpdir } from 'node:os';

const TIMEOUT_MS = 120_000;
const WEB_SEARCH = 'WebSearch';
const DISALLOWED_TOOLS = [
  'Bash', 'Edit', 'MultiEdit', 'Write', 'Read', 'NotebookEdit', 'Glob', 'Grep',
  'LS', 'WebFetch', 'Task', 'Agent', 'TodoWrite', 'KillShell', 'BashOutput',
].join(',');
const FIXED_ARGUMENTS = [
  '-p', '--input-format', 'stream-json', '--output-format', 'stream-json',
  '--verbose', '--include-partial-messages',
  '--tools', WEB_SEARCH, '--allowedTools', WEB_SEARCH,
  `--disallowedTools=${DISALLOWED_TOOLS}`,
  '--strict-mcp-config', '--setting-sources', '', '--no-session-persistence',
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
 * The CLI arguments for a run request, or null when a field is missing. Each
 * value is glued to its flag with "=", so a value starting with "--" stays a
 * value.
 */
export function cliArguments(request) {
  const fields = Object.entries(TEXT_FIELDS);
  const complete = fields.every(([field]) => typeof request[field] === 'string')
    && typeof request.message === 'object' && request.message !== null;
  if (!complete) {
    return null;
  }
  return [...FIXED_ARGUMENTS, ...fields.map(([field, flag]) => `${flag}=${request[field]}`)];
}

function cliEnvironment() {
  return Object.fromEntries(PASSED_ENVIRONMENT
    .filter((name) => process.env[name] !== undefined)
    .map((name) => [name, process.env[name]]));
}

/**
 * Starts the CLI, writes the message to its stdin and pipes stdout into the
 * response. The CLI is killed when the caller hangs up or the timeout passes.
 */
export function runCli(cliArgs, message, response) {
  response.writeHead(200, { 'Content-Type': 'application/x-ndjson' });
  response.flushHeaders();
  const cli = spawn('claude', cliArgs, {
    cwd: tmpdir(), env: cliEnvironment(), stdio: ['pipe', 'pipe', 'ignore'],
  });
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
