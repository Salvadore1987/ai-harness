#!/usr/bin/env node
// Demo `claude` for the manuals: speaks the stream-json of `claude -p` as harness drives it, so
// the chapters about the Claude Code provider show real harness output without a Claude account.
// `--version` prints a version; `mcp_status` reports the server `harness` connected; a user
// message gets `system/init`, a streamed answer and `result`. In agent mode (with
// `--mcp-config`) it first reads Calc.java through the `read_file` tool of the harness MCP
// server, as Claude Code would.
import { readFileSync } from 'node:fs';
import { createInterface } from 'node:readline';

const VERSION = '2.1.353 (Claude Code)';
const CALC = 'src/main/java/demo/Calc.java';

const args = process.argv.slice(2);
if (args[0] === '--version') {
  process.stdout.write(`${VERSION}\n`);
  process.exit(0);
}
const flag = (name) => {
  const index = args.indexOf(name);
  return index < 0 ? null : args[index + 1];
};
const sessionId = flag('--session-id') ?? flag('--resume') ?? 'demo-session';
const model = flag('--model') ?? 'fable';
const mcpFile = flag('--mcp-config');
const mcp =
  mcpFile === null ? null : Object.values(JSON.parse(readFileSync(mcpFile, 'utf-8')).mcpServers)[0];
const out = (line) => process.stdout.write(`${JSON.stringify(line)}\n`);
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

function stream(text) {
  out({ type: 'stream_event', event: { type: 'message_start' } });
  for (const piece of text.match(/.{1,24}/gsu) ?? []) {
    out({
      type: 'stream_event',
      event: { type: 'content_block_delta', index: 0, delta: { type: 'text_delta', text: piece } },
    });
  }
}

async function turn(text) {
  out({ type: 'system', subtype: 'init', session_id: sessionId, cwd: process.cwd(), model });
  let answer = 'OK';
  if (mcp !== null) {
    const source = await callTool('read_file', { path: CALC });
    answer = source.includes('divide')
      ? 'В `Calc` два метода. `add` переполняется молча, а `divide` бросит ' +
        '`ArithmeticException` при `b == 0`: стоит проверить делитель и описать поведение ' +
        'в Javadoc. Тестов на эти случаи в проекте нет.'
      : `Не удалось прочитать ${CALC}.`;
  } else if (!text.includes('OK')) {
    answer = 'Это демо-claude для руководства.';
  }
  stream(answer);
  out({
    type: 'result',
    subtype: 'success',
    is_error: false,
    result: answer,
    duration_ms: 2400,
    session_id: sessionId,
    total_cost_usd: 0.0184,
    usage: {
      input_tokens: 6120,
      output_tokens: 96,
      cache_read_input_tokens: 0,
      cache_creation_input_tokens: 0,
    },
    modelUsage: {
      'claude-sonnet-5-5': { costUSD: 0.0184, contextWindow: 1000000, maxOutputTokens: 64000 },
    },
    terminal_reason: 'completed',
  });
}

for await (const line of createInterface({ input: process.stdin })) {
  const message = JSON.parse(line);
  if (message.type === 'control_request') {
    out({
      type: 'control_response',
      response: {
        subtype: 'success',
        request_id: message.request_id,
        response:
          message.request.subtype === 'mcp_status'
            ? { mcpServers: mcp === null ? [] : [{ name: 'harness', status: 'connected' }] }
            : {},
      },
    });
  } else if (message.type === 'user') {
    await turn(String(message.message.content));
  }
}
