import { chmod, mkdir, readFile, writeFile } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import { join } from 'node:path';

export const CLAUDE_VERSION = '2.1.353 (Claude Code)';
export const CLAUDE_ANSWER = 'Ответ Claude Code.';
/** A message with this word makes the fake read `README.md` through the harness tools. */
export const CLAUDE_READ_TRIGGER = 'README';
export const CLAUDE_READ_DONE = 'README прочитан через harness.';

/**
 * Program of the fake: stream-json on stdin and stdout like `claude -p`. It answers
 * `mcp_status` with the server `harness` connected, and a user message with `system/init`, a
 * streamed text and `result`. A message with {@link CLAUDE_READ_TRIGGER} first calls `read_file`
 * on the MCP server of `--mcp-config`, as Claude Code would. Every start appends its arguments
 * to `starts.jsonl`.
 */
const PROGRAM = String.raw`
const fs = require('node:fs');
const readline = require('node:readline');
const { dir, version, answer, trigger, readDone } = JSON.parse(process.env.FAKE_CLAUDE_CONFIG);
const args = process.argv.slice(2);
fs.appendFileSync(dir + '/starts.jsonl', JSON.stringify(args) + '\n');
if (args[0] === '--version') {
  process.stdout.write(version + '\n');
  process.exit(0);
}
const flag = (name) => {
  const index = args.indexOf(name);
  return index < 0 ? null : args[index + 1];
};
const sessionId = flag('--session-id') ?? flag('--resume') ?? 'fake-session';
const mcpFile = flag('--mcp-config');
const mcp = mcpFile === null
  ? null
  : Object.values(JSON.parse(fs.readFileSync(mcpFile, 'utf-8')).mcpServers)[0];
const out = (line) => process.stdout.write(JSON.stringify(line) + '\n');
let rpcId = 0;

async function callTool(name, toolArgs) {
  const response = await fetch(mcp.url, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json, text/event-stream',
      Authorization: mcp.headers.Authorization,
    },
    body: JSON.stringify({
      jsonrpc: '2.0',
      id: ++rpcId,
      method: 'tools/call',
      params: { name, arguments: toolArgs },
    }),
  });
  const body = await response.json();
  return (body.result?.content ?? []).map((part) => part.text ?? '').join('');
}

async function turn(text) {
  out({ type: 'system', subtype: 'init', session_id: sessionId, cwd: process.cwd() });
  let reply = answer;
  if (mcp !== null && text.includes(trigger)) {
    const content = await callTool('read_file', { path: 'README.md' });
    reply = content.includes('Проект для e2e') ? readDone : 'README не прочитан: ' + content;
  }
  out({ type: 'stream_event', event: { type: 'message_start' } });
  out({
    type: 'stream_event',
    event: { type: 'content_block_delta', index: 0, delta: { type: 'text_delta', text: reply } },
  });
  out({
    type: 'result',
    subtype: 'success',
    is_error: false,
    result: reply,
    duration_ms: 20,
    session_id: sessionId,
    total_cost_usd: 0.0012,
    usage: { input_tokens: 120, output_tokens: 8, cache_read_input_tokens: 0, cache_creation_input_tokens: 0 },
    modelUsage: { 'claude-opus-fake': { costUSD: 0.0012, contextWindow: 200000, maxOutputTokens: 32000 } },
    terminal_reason: 'completed',
  });
}

(async () => {
  for await (const line of readline.createInterface({ input: process.stdin })) {
    const message = JSON.parse(line);
    if (message.type === 'control_request') {
      const subtype = message.request.subtype;
      out({
        type: 'control_response',
        response: {
          subtype: 'success',
          request_id: message.request_id,
          response: subtype === 'mcp_status'
            ? { mcpServers: mcp === null ? [] : [{ name: 'harness', status: 'connected' }] }
            : {},
        },
      });
    } else if (message.type === 'user') {
      await turn(String(message.message.content));
    }
  }
})();
`;

/**
 * A fake `claude` in a folder of the test: a Node script and a wrapper that runs it with the
 * Node of the tests, since the harness starts `claude` with its own `PATH`.
 */
export class FakeClaude {
  private readonly dir: string;

  private constructor(dir: string) {
    this.dir = dir;
  }

  /** Path of the program for the provider form. */
  get executable(): string {
    return join(this.dir, 'claude');
  }

  static async in(dir: string): Promise<FakeClaude> {
    await mkdir(dir, { recursive: true });
    const script = join(dir, 'fake-claude.cjs');
    await writeFile(script, PROGRAM);
    const config = JSON.stringify({
      dir,
      version: CLAUDE_VERSION,
      answer: CLAUDE_ANSWER,
      trigger: CLAUDE_READ_TRIGGER,
      readDone: CLAUDE_READ_DONE,
    });
    const wrapper = join(dir, 'claude');
    await writeFile(
      wrapper,
      `#!/bin/sh\nFAKE_CLAUDE_CONFIG=${quote(config)} exec ${quote(process.execPath)} ${quote(script)} "$@"\n`,
    );
    await chmod(wrapper, 0o755);
    return new FakeClaude(dir);
  }

  /** Arguments of every start, oldest first. */
  async starts(): Promise<string[][]> {
    const file = join(this.dir, 'starts.jsonl');
    if (!existsSync(file)) {
      return [];
    }
    return (await readFile(file, 'utf-8'))
      .split('\n')
      .filter((line) => line !== '')
      .map((line) => JSON.parse(line) as string[]);
  }
}

function quote(value: string): string {
  return `'${value.replace(/'/g, `'\\''`)}'`;
}
