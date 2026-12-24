// Fake `harness serve --stdio` for HarnessProcess tests. Behaviour is chosen by FAKE_MODE:
//   normal       answers initialize, echo, shutdown; sends a notification after initialize
//   crash        writes to stderr and exits with code 3 before answering
//   bad-protocol answers initialize with -32003
//   old-protocol answers initialize as a harness of protocol 1
//   hang         answers initialize but ignores shutdown and stdin end (needs SIGTERM)
import { createInterface } from 'node:readline';

const mode = process.env.FAKE_MODE ?? 'normal';
const send = (message) =>
  process.stdout.write(`${JSON.stringify({ jsonrpc: '2.0', ...message })}\n`);

if (mode === 'crash') {
  process.stderr.write('boom: native image crashed\n');
  process.exit(3);
}

if (mode === 'hang') {
  process.stdin.on('end', () => undefined);
  setInterval(() => undefined, 1000);
}

const lines = createInterface({ input: process.stdin });
lines.on('line', (line) => {
  const request = JSON.parse(line);
  switch (request.method) {
    case 'initialize':
      if (mode === 'bad-protocol') {
        send({
          id: request.id,
          error: { code: -32003, message: 'Несовместимая версия протокола' },
        });
        return;
      }
      send({
        id: request.id,
        result: {
          protocolVersion: mode === 'old-protocol' ? '1' : '4',
          harnessVersion: 'fake',
          providers: [{ provider: 'ollama', available: true, active: true, defaultModel: 'm' }],
          state: {
            sessionId: null,
            title: null,
            cwd: process.cwd(),
            provider: 'ollama',
            model: 'm',
            mode: 'chat',
            thinkingEnabled: false,
            thinkingSupported: false,
            toolsSupported: true,
            memoryEnabled: true,
            knowledgeEnabled: true,
            agentAutostart: false,
          },
          args: process.argv.slice(2),
        },
      });
      send({ method: 'log', params: { level: 'info', message: 'hello' } });
      return;
    case 'shutdown':
      if (mode === 'hang') {
        return;
      }
      send({ id: request.id, result: {} });
      process.exit(0);
      return;
    case 'session.list':
      send({ id: request.id, result: { sessions: [], echo: request.params } });
      return;
    case 'crash.now':
      process.exit(7);
      return;
    default:
      send({
        id: request.id,
        error: { code: -32601, message: 'Неизвестный метод', data: { harnessCode: '000000' } },
      });
  }
});
lines.on('close', () => {
  if (mode !== 'hang') {
    process.exit(0);
  }
});
