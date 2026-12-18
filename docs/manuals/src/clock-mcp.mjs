// Minimal stdio MCP server with one tool, for documentation.
import { createInterface } from 'node:readline';
const send = (m) => process.stdout.write(JSON.stringify(m) + '\n');
createInterface({ input: process.stdin }).on('line', (line) => {
  if (!line.trim()) return;
  const m = JSON.parse(line);
  if (m.id === undefined) return;
  if (m.method === 'initialize') {
    send({ jsonrpc: '2.0', id: m.id, result: { protocolVersion: m.params?.protocolVersion ?? '2025-06-18', capabilities: { tools: {} }, serverInfo: { name: 'clock', version: '1.0.0' } } });
  } else if (m.method === 'tools/list') {
    send({ jsonrpc: '2.0', id: m.id, result: { tools: [
      { name: 'now', description: 'Current date and time in a time zone', inputSchema: { type: 'object', properties: { timezone: { type: 'string', description: 'IANA time zone, e.g. Europe/Moscow' } } } },
      { name: 'convert', description: 'Convert a time between time zones', inputSchema: { type: 'object', properties: { time: { type: 'string' }, from: { type: 'string' }, to: { type: 'string' } }, required: ['time', 'from', 'to'] } },
    ] } });
  } else if (m.method === 'tools/call') {
    send({ jsonrpc: '2.0', id: m.id, result: { content: [{ type: 'text', text: '2026-12-18T21:42:07+03:00 (Europe/Moscow)' }] } });
  } else if (m.method === 'ping') {
    send({ jsonrpc: '2.0', id: m.id, result: {} });
  } else {
    send({ jsonrpc: '2.0', id: m.id, error: { code: -32601, message: 'Method not found' } });
  }
});
