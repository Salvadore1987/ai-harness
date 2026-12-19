import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import type { AddressInfo } from 'node:net';

export const OPENAI_MODEL = 'deepseek-v4-pro';
export const OPENAI_ANSWER = 'Ответ OpenAI-совместимого API.';

interface ChatRequest {
  model?: string;
  messages?: { role: string; content?: unknown }[];
  stream?: boolean;
}

/**
 * The part of an OpenAI-compatible API the harness uses: the model list and streamed chat
 * completions with a fixed answer. Records the requests and their `Authorization` headers.
 */
export class FakeOpenAi {
  readonly chats: ChatRequest[] = [];
  readonly authorizations: string[] = [];
  private server: Server | null = null;

  /** Base address of the API, as a provider configuration takes it. */
  get url(): string {
    const address = this.server?.address() as AddressInfo | null;
    if (address == null) {
      throw new Error('Fake OpenAI API is not running');
    }
    return `http://127.0.0.1:${String(address.port)}/v1`;
  }

  async start(): Promise<void> {
    const server = createServer((request, response) => {
      void this.handle(request, response);
    });
    await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
    this.server = server;
  }

  async stop(): Promise<void> {
    const server = this.server;
    this.server = null;
    if (server !== null) {
      server.closeAllConnections();
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  }

  private async handle(request: IncomingMessage, response: ServerResponse): Promise<void> {
    const body = await readBody(request);
    this.authorizations.push(request.headers.authorization ?? '');
    const route = `${request.method ?? 'GET'} ${request.url ?? '/'}`;
    switch (route) {
      case 'GET /v1/models':
        json(response, {
          object: 'list',
          data: [{ id: OPENAI_MODEL, object: 'model', context_window: 1_048_576 }],
        });
        return;
      case 'POST /v1/chat/completions':
        this.chat(JSON.parse(body) as ChatRequest, response);
        return;
      default:
        response.writeHead(404).end();
    }
  }

  private chat(request: ChatRequest, response: ServerResponse): void {
    this.chats.push(request);
    const model = request.model ?? OPENAI_MODEL;
    response.writeHead(200, { 'Content-Type': 'text/event-stream' });
    const chunks = [
      chunk(model, { role: 'assistant', content: OPENAI_ANSWER }, null),
      chunk(model, {}, 'stop'),
    ];
    for (const item of chunks) {
      response.write(`data: ${JSON.stringify(item)}\n\n`);
    }
    response.end('data: [DONE]\n\n');
  }
}

function chunk(model: string, delta: object, finishReason: string | null): object {
  return {
    id: 'chatcmpl-e2e',
    object: 'chat.completion.chunk',
    created: Math.floor(Date.now() / 1000),
    model,
    choices: [{ index: 0, delta, finish_reason: finishReason }],
  };
}

function json(response: ServerResponse, value: unknown): void {
  response.writeHead(200, { 'Content-Type': 'application/json' });
  response.end(JSON.stringify(value));
}

async function readBody(request: IncomingMessage): Promise<string> {
  const parts: Buffer[] = [];
  for await (const part of request) {
    parts.push(part as Buffer);
  }
  return Buffer.concat(parts).toString('utf-8');
}
