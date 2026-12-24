import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import type { AddressInfo } from 'node:net';

export const FAKE_MODEL = 'fake-model:1b';
export const ANSWER = 'Привет! Я фейковая модель.';
export const THOUGHT = 'Пользователь здоровается.';
export const NOTE_PATH = 'notes.md';
export const NOTE_CONTENT = '# Заметки\n\nСоздано агентом.\n';
export const NOTE_DONE = 'Файл notes.md создан.';
/** Rule the fake model writes into INIT.md on `/init`. */
export const INIT_RULE = 'Отвечай кратко и по делу.';
export const INIT_CONTENT = `# Проект\n\n## Соглашения\n\n- ${INIT_RULE}\n`;
/** A request with this word makes the model search the knowledge base. */
export const SEARCH_TRIGGER = 'найди';
export const SEARCH_DONE = 'Ответ по базе знаний.';
/** A request with this word makes the model ask for a new chat with `FORK_MESSAGE`. */
export const FORK_TRIGGER = 'открой чат';
export const FORK_MESSAGE = 'Расскажи про GraalVM';
/** A request with this word makes the model present a plan and, once approved, write the note. */
export const PLAN_TRIGGER = 'спланируй';
/** A workflow reviewer with this in its prompt chooses the outcome `invalid`. */
export const REJECT_TRIGGER = 'отклони';
export const PLAN_TITLE = 'План заметки';
/** A request with this word makes the model run the agents `lead` and `writer` at once. */
export const AGENTS_TRIGGER = 'поручи';
export const AGENTS_DONE = 'Агенты закончили.';
/** A request with this word makes the model create the agent `newcomer`. */
export const NEW_AGENT_TRIGGER = 'заведи агента';
export const NEW_AGENT_ROLE = 'Ты новичок.';
/** Roles the fake model knows by the system prompt: `lead` runs `reader`, `writer` writes. */
export const AGENT_ROLES = {
  lead: { role: 'Ты ведущий.', answer: 'Ведущий: всё проверено.' },
  reader: { role: 'Ты читатель.', answer: 'Читатель: прочёл README.' },
  writer: { role: 'Ты писатель.', answer: 'Писатель: заметка готова.' },
};
export const INIT_DONE = 'INIT.md записан.';

interface ChatMessage {
  role: string;
  content?: string;
}

interface ChatRequest {
  model?: string;
  messages?: ChatMessage[];
  stream?: boolean;
  think?: boolean;
  /** Tools offered to the model. */
  tools?: { function: { name: string } }[];
}

/**
 * The part of the Ollama HTTP API the harness uses, with a scripted model: a request containing
 * «создай» makes it call `write_file`, «найди» — `knowledge_search`, the `/init` request makes it write `INIT.md`, the tool
 * result makes it confirm, agents answer by their role, anything else gets a short answer after a thought.
 */
export class FakeOllama {
  readonly chats: ChatRequest[] = [];
  private server: Server | null = null;

  get url(): string {
    const address = this.server?.address() as AddressInfo | null;
    if (address == null) {
      throw new Error('Fake Ollama is not running');
    }
    return `http://127.0.0.1:${String(address.port)}`;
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
    const route = `${request.method ?? 'GET'} ${request.url ?? '/'}`;
    switch (route) {
      case 'GET /api/tags':
        json(response, { models: [{ name: FAKE_MODEL, model: FAKE_MODEL }] });
        return;
      case 'POST /api/show':
        json(response, {
          details: { parameter_size: '1B', quantization_level: 'Q4_K_M' },
          capabilities: ['completion', 'tools', 'thinking'],
        });
        return;
      case 'GET /api/ps':
        json(response, { models: [{ name: FAKE_MODEL, context_length: 32768 }] });
        return;
      case 'POST /api/generate':
        json(response, { done: true });
        return;
      case 'POST /api/embed': {
        // Every text gets the same vector: whatever is indexed is found.
        const { model, input } = JSON.parse(body) as { model: string; input: string | string[] };
        json(response, { model, embeddings: [input].flat().map(() => [1, 0, 0, 0]) });
        return;
      }
      case 'POST /api/chat':
        this.chat(JSON.parse(body) as ChatRequest, response);
        return;
      default:
        response.writeHead(404).end();
    }
  }

  private chat(request: ChatRequest, response: ServerResponse): void {
    this.chats.push(request);
    const messages = request.messages ?? [];
    const last = messages.at(-1);
    const chunks: object[] = [];
    // The turn answers the `/init` request when the latest user message is that request.
    const lastUser = messages.filter((item) => item.role === 'user').at(-1);
    const init = (lastUser?.content ?? '').startsWith('/init — ');
    const planning = (lastUser?.content ?? '').includes(PLAN_TRIGGER);
    const results = messages.slice(messages.lastIndexOf(lastUser ?? { role: '' })).length - 1;
    const writeNote = {
      function: { name: 'write_file', arguments: { path: NOTE_PATH, content: NOTE_CONTENT } },
    };
    const runAgent = (agent: string, task: string) => ({
      function: { name: 'agent_run', arguments: { agent, task } },
    });
    const { lead, reader, writer } = AGENT_ROLES;
    const system = messages[0]?.role === 'system' ? (messages[0].content ?? '') : '';
    const agent = [lead, reader, writer].find(({ role }) => system.includes(role));
    if (agent !== undefined) {
      const call =
        agent === lead
          ? runAgent('reader', 'прочитай README')
          : agent === writer
            ? writeNote
            : null;
      chunks.push(
        call !== null && last?.role !== 'tool'
          ? message({ content: '', tool_calls: [call] })
          : message({ content: agent.answer }),
      );
    } else if ((lastUser?.content ?? '').includes(AGENTS_TRIGGER)) {
      chunks.push(
        last === lastUser
          ? message({
              content: '',
              tool_calls: [runAgent('lead', 'проверь проект'), runAgent('writer', 'запиши итог')],
            })
          : message({ content: AGENTS_DONE }),
      );
    } else if ((last?.content ?? '').includes(NEW_AGENT_TRIGGER)) {
      const definition = {
        name: 'newcomer',
        description: 'Когда нужен новичок',
        provider: 'ollama',
        model: FAKE_MODEL,
        systemPrompt: NEW_AGENT_ROLE,
      };
      chunks.push(
        message({
          content: '',
          tool_calls: [
            { function: { name: 'agent_create', arguments: { scope: 'project', definition } } },
          ],
        }),
      );
    } else if (planning && last === lastUser) {
      const plan = `# ${PLAN_TITLE}\n\n1. Создать ${NOTE_PATH}`;
      chunks.push(
        message({
          content: '',
          tool_calls: [{ function: { name: 'present_plan', arguments: { plan } } }],
        }),
      );
    } else if (planning && results === 2) {
      // The assistant message with the plan and its result: the plan was approved.
      chunks.push(message({ content: '', tool_calls: [writeNote] }));
    } else if (last?.role === 'tool') {
      const searched = (lastUser?.content ?? '').includes(SEARCH_TRIGGER);
      chunks.push(message({ content: init ? INIT_DONE : searched ? SEARCH_DONE : NOTE_DONE }));
    } else if (init && last === lastUser) {
      chunks.push(
        message({
          content: '',
          tool_calls: [
            {
              function: {
                name: 'write_file',
                arguments: { path: 'INIT.md', content: INIT_CONTENT },
              },
            },
          ],
        }),
      );
    } else if ((last?.content ?? '').includes(SEARCH_TRIGGER)) {
      const query = last?.content ?? '';
      chunks.push(
        message({
          content: '',
          tool_calls: [{ function: { name: 'knowledge_search', arguments: { query } } }],
        }),
      );
    } else if ((last?.content ?? '').includes(FORK_TRIGGER)) {
      chunks.push(
        message({
          content: '',
          tool_calls: [{ function: { name: 'chat_create', arguments: { message: FORK_MESSAGE } } }],
        }),
      );
    } else if ((last?.content ?? '').includes(REJECT_TRIGGER)) {
      chunks.push(
        message({
          content: '',
          tool_calls: [
            { function: { name: 'workflow_outcome', arguments: { outcome: 'invalid' } } },
          ],
        }),
      );
    } else if ((last?.content ?? '').includes('создай')) {
      chunks.push(
        message({
          content: '',
          tool_calls: [writeNote],
        }),
      );
    } else {
      if (request.think === true) {
        chunks.push(message({ content: '', thinking: THOUGHT }));
      }
      // Streamed in two parts, as a real model would.
      chunks.push(message({ content: ANSWER.slice(0, 8) }), message({ content: ANSWER.slice(8) }));
    }

    if (request.stream === false) {
      const content = chunks
        .map((chunk) => (chunk as { message: { content: string } }).message.content)
        .join('');
      json(response, { ...message({ content }), ...DONE });
      return;
    }
    response.writeHead(200, { 'Content-Type': 'application/x-ndjson' });
    for (const chunk of [...chunks, { ...message({ content: '' }), ...DONE }]) {
      response.write(`${JSON.stringify(chunk)}\n`);
    }
    response.end();
  }
}

const DONE = { done: true, done_reason: 'stop', prompt_eval_count: 120, eval_count: 12 };

function message(fields: Record<string, unknown>): object {
  return {
    model: FAKE_MODEL,
    created_at: new Date().toISOString(),
    message: { role: 'assistant', ...fields },
    done: false,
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
