// Scripted "model" speaking the Ollama HTTP API, for documentation screenshots.
import { createServer } from 'node:http';

export const MODEL = 'qwen3.5:27b';

const CALC_OLD = '  public int divide(int a, int b) {\n    return a / b;\n  }';
const CALC_NEW =
  '  public int divide(int a, int b) {\n    if (b == 0) {\n      throw new IllegalArgumentException("Деление на ноль");\n    }\n    return a / b;\n  }';

export const INIT_MD = `# Проект

Калькулятор на Java 25: библиотека \`Calc\` и CLI поверх неё.

## Сборка и запуск

- \`./gradlew build\` — компиляция и тесты
- \`./gradlew run --args="2 + 2"\` — запуск CLI

## Структура

- \`src/main/java/demo\` — код
- \`src/test/java/demo\` — тесты JUnit 5

## Соглашения

- Тесты пишем по AAA, один сценарий — один тест.
- Ошибки ввода — \`IllegalArgumentException\` с сообщением на русском.

## Нельзя

- Менять публичный API \`Calc\` без обновления README.
`;

const tc = (name, args) => ({ tool_calls: [{ function: { name, arguments: args } }] });

/** Scenario: matched on the last user message, step = tool results since it. */
const SCENARIOS = [
  // Agents of the fixture: the tasks the chat gives them, then the chat itself.
  {
    match: (t) => t.startsWith('Проверь Calc.java') || t.startsWith('Проверь код по задаче'),
    steps: [
      tc('read_file', { path: 'src/main/java/demo/Calc.java' }),
      {
        content:
          '1. **Блокирующее:** `divide` не проверяет делитель, при `b == 0` будет `ArithmeticException`.\n2. Мелкое: у `add` и `divide` нет Javadoc.',
      },
    ],
  },
  {
    match: (t) => t.startsWith('Найди, где используется Calc'),
    steps: [
      tc('grep', { pattern: 'Calc' }),
      { content: '`Calc` объявлен в `src/main/java/demo/Calc.java`, других обращений к нему в коде нет.' },
    ],
  },
  {
    match: (t) => t.includes('java-reviewer') && t.includes('researcher'),
    steps: [
      {
        tool_calls: [
          ...tc('agent_run', { agent: 'java-reviewer', task: 'Проверь Calc.java: ошибки и крайние случаи' }).tool_calls,
          ...tc('agent_run', { agent: 'researcher', task: 'Найди, где используется Calc' }).tool_calls,
        ],
      },
      {
        content:
          'Итог двух агентов:\n\n- **java-reviewer:** `Calc.divide` не проверяет делитель — это нужно исправить.\n- **researcher:** `Calc` больше нигде не используется, правка безопасна.',
      },
    ],
  },
  {
    match: (t) => t.startsWith('Создай агента test-writer'),
    steps: [
      tc('agent_create', {
        scope: 'project',
        definition: {
          name: 'test-writer',
          description: 'Пишет тесты JUnit 5 по схеме AAA.',
          provider: 'ollama',
          model: MODEL,
          systemPrompt: 'Пиши тесты JUnit 5 по схеме Arrange / Act / Assert. Код продукта не меняй.',
        },
      }),
      { content: 'Агент `test-writer` создан, его можно вызвать со следующего сообщения.' },
    ],
  },
  // Nodes of the workflow `feature` of the fixture: matched on the start of their prompts.
  {
    match: (t) => t.startsWith('Составь план, файлы не меняй'),
    steps: [
      tc('read_file', { path: 'src/main/java/demo/Calc.java' }),
      {
        thinking: 'Делитель не проверяется: при b == 0 будет ArithmeticException.',
        content:
          '1. В `Calc.divide` при `b == 0` бросать `IllegalArgumentException("Деление на ноль")`.\n2. Добавить тест `CalcTest.divide_ByZero_Throws`.\n3. Публичный API не менять.',
      },
    ],
  },
  {
    match: (t) => t.startsWith('Реализуй план'),
    steps: [
      tc('write_file', {
        path: 'src/test/java/demo/CalcTest.java',
        content:
          'package demo;\n\nimport static org.junit.jupiter.api.Assertions.assertThrows;\n\nimport org.junit.jupiter.api.Test;\n\nclass CalcTest {\n\n  @Test\n  void divide_ByZero_Throws() {\n    assertThrows(IllegalArgumentException.class, () -> new Calc().divide(1, 0));\n  }\n}\n',
      }),
      { content: 'Добавил тест `CalcTest.divide_ByZero_Throws`; проверка делителя — следующим шагом в `Calc.divide`.' },
    ],
  },
  {
    match: (t) => t.startsWith('Найди ошибки в реализации'),
    steps: [
      tc('read_file', { path: 'src/test/java/demo/CalcTest.java' }),
      { content: 'Ошибок нет: тест проверяет тип исключения. Стоит проверить и текст сообщения.' },
    ],
  },
  {
    match: (t) => t.startsWith('Проверь стиль изменений'),
    steps: [{ content: 'Стиль в порядке: имя теста по схеме метод_условие_результат, AAA соблюдён.' }],
  },
  {
    match: (t) => t.includes('Follow the skill "commit-message"'),
    steps: [
      {
        thinking: 'Skill просит Conventional Commits; пользователь хочет только тему.',
        content: '```text\nfix(calc): reject division by zero\n```',
      },
    ],
  },
  {
    match: (t) => t.startsWith('/init — '),
    steps: [
      tc('list_dir', { path: '.' }),
      tc('read_file', { path: 'build.gradle.kts' }),
      tc('write_file', { path: 'INIT.md', content: INIT_MD }),
      {
        thinking: 'Проект небольшой: Gradle, один пакет demo. Правила записаны.',
        content:
          'Записал **INIT.md**: описание проекта, команды сборки, структура, соглашения и запреты. Правила действуют со следующего хода.',
      },
    ],
  },
  {
    match: (t) => /спланируй/i.test(t),
    steps: [
      tc('read_file', { path: 'src/main/java/demo/Calc.java' }),
      tc('present_plan', {
        plan: '# Проверка делителя\n\n1. В `Calc.divide` бросать `IllegalArgumentException`, если `b == 0`.\n2. Публичный API не менять.\n\nПроверка: `./gradlew build`.',
      }),
      tc('edit_file', { path: 'src/main/java/demo/Calc.java', oldText: CALC_OLD, newText: CALC_NEW }),
      { content: 'План выполнен: `Calc.divide` проверяет делитель.' },
    ],
  },
  {
    match: (t) => /нулевого делителя/i.test(t),
    steps: [
      tc('edit_file', { path: 'src/main/java/demo/Calc.java', oldText: CALC_OLD, newText: CALC_NEW }),
      tc('run_command', { command: 'echo "BUILD SUCCESSFUL in 2s"' }),
      { content: 'Готово: при `b == 0` метод бросает `IllegalArgumentException`, сборка проходит.' },
    ],
  },
  {
    match: (t) => /деление на ноль/i.test(t),
    steps: [
      tc('read_file', { path: 'src/main/java/demo/Calc.java' }),
      tc('edit_file', { path: 'src/main/java/demo/Calc.java', oldText: CALC_OLD, newText: CALC_NEW }),
      tc('write_file', {
        path: 'CHANGELOG.md',
        content: '# Изменения\n\n## 0.2.0\n\n- `Calc.divide` бросает `IllegalArgumentException` при делении на ноль.\n',
      }),
      tc('run_command', { command: 'echo "BUILD SUCCESSFUL in 2s"' }),
      {
        thinking:
          'Проверка добавлена, сборка прошла. Осталось кратко описать изменения пользователю.',
        content:
          'Готово:\n\n1. В `Calc.divide` добавлена проверка делителя — при `b == 0` метод бросает `IllegalArgumentException("Деление на ноль")`.\n2. Изменение описано в `CHANGELOG.md`.\n3. `./gradlew build` проходит.\n\nФайлы — в правой панели, у `Calc.java` есть вкладка «Изменения».',
      },
    ],
  },
  {
    match: (t) => /запомни/i.test(t),
    steps: [
      tc('memory_save', { text: 'Тесты проекта запускаются командой ./gradlew test', scope: 'project' }),
      { content: 'Запомнил для этого проекта: тесты запускаются командой `./gradlew test`.' },
    ],
  },
  {
    match: (t) => /релиз/i.test(t),
    steps: [
      tc('knowledge_search', { query: 'как выпустить релиз' }),
      {
        content:
          'По вашему справочнику (`release.md`) релиз выпускает дежурный по четвергам:\n\n1. обновить версию в `build.gradle.kts`;\n2. дописать `CHANGELOG.md`;\n3. поставить тег `vX.Y.Z` — сборку опубликует CI.',
      },
    ],
  },
  {
    match: (t) => /сообщение коммита/i.test(t),
    steps: [
      tc('skill', { name: 'commit-message' }),
      {
        thinking: 'Изменён только Calc.divide — тип fix, область calc.',
        content:
          '```text\nfix(calc): reject division by zero\n\nCalc.divide now throws IllegalArgumentException when the divisor is 0\ninstead of failing with ArithmeticException.\n```',
      },
    ],
  },
  {
    match: (t) => /сколько времени|который час/i.test(t),
    steps: [
      tc('mcp__clock__now', { timezone: 'Europe/Moscow' }),
      { content: 'Сейчас **21:42** по Москве (данные MCP-сервера `clock`).' },
    ],
  },
  {
    match: (t) => /record/i.test(t),
    steps: [
      {
        thinking:
          'Нужно сравнить record и обычный класс: неизменяемость, сгенерированные методы, наследование. Короткий пример поможет.',
        content: `**record** — компактная форма неизменяемого класса-носителя данных. Компилятор сам создаёт конструктор, геттеры, \`equals\`, \`hashCode\` и \`toString\`.

| | \`record\` | \`class\` |
|---|---|---|
| Поля | \`final\`, задаются в заголовке | любые |
| \`equals\` / \`hashCode\` | по всем компонентам | от \`Object\` |
| Наследование | нельзя расширять | можно |

\`\`\`java
public record Point(int x, int y) {
  public Point {
    if (x < 0 || y < 0) {
      throw new IllegalArgumentException("Координаты не отрицательные");
    }
  }
}
\`\`\`

Используйте record для DTO, команд и значений; класс — когда нужно изменяемое состояние или наследование.`,
      },
    ],
  },
];

const DEFAULT = {
  thinking: 'Короткий вопрос — короткий ответ.',
  content: 'Готово. Если нужно, уточните задачу — например, какой файл посмотреть.',
};

function plan(messages) {
  const lastUserIndex = messages.map((m) => m.role).lastIndexOf('user');
  const userText = lastUserIndex >= 0 ? messages[lastUserIndex].content ?? '' : '';
  const step = messages.slice(lastUserIndex + 1).filter((m) => m.role === 'tool').length;
  const scenario = SCENARIOS.find((s) => s.match(userText));
  if (scenario === undefined) return DEFAULT;
  return scenario.steps[Math.min(step, scenario.steps.length - 1)];
}

/** Texts with common words get close vectors: enough for the demo to find the right document. */
function embed(text) {
  const vector = new Array(256).fill(0);
  for (const word of text.toLowerCase().match(/[\p{L}\d]{4,}/gu) ?? []) {
    let hash = 0;
    for (const char of word.slice(0, 5)) hash = (hash * 31 + char.codePointAt(0)) % 256;
    vector[hash] += 1;
  }
  vector[0] += 0.1;
  return vector;
}

const DONE = { done: true, done_reason: 'stop', prompt_eval_count: 1840, eval_count: 96 };
const msg = (fields) => ({ model: MODEL, created_at: new Date().toISOString(), message: { role: 'assistant', content: '', ...fields }, done: false });

export function startDemoOllama(port = 0) {
  const server = createServer(async (req, res) => {
    const parts = [];
    for await (const p of req) parts.push(p);
    const body = Buffer.concat(parts).toString('utf-8');
    const json = (v) => { res.writeHead(200, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(v)); };
    const route = `${req.method} ${req.url}`;
    if (route === 'GET /api/tags') return json({ models: [{ name: MODEL, model: MODEL }, { name: 'gemma3:12b', model: 'gemma3:12b' }] });
    if (route === 'POST /api/show') return json({ details: { parameter_size: '27B', quantization_level: 'Q4_K_M' }, capabilities: ['completion', 'tools', 'thinking'] });
    if (route === 'GET /api/ps') return json({ models: [{ name: MODEL, model: MODEL, size: 17e9, size_vram: 17e9, context_length: 65536, expires_at: new Date(Date.now() + 1800e3).toISOString() }] });
    if (route === 'POST /api/embed') {
      const { model, input } = JSON.parse(body);
      return json({ model, embeddings: [input].flat().map(embed) });
    }
    if (route === 'POST /api/generate') return json({ done: true });
    // The same model behind an OpenAI-compatible /v1, for the providers chapter.
    if (route === 'GET /v1/models') return json({ object: 'list', data: [{ id: MODEL, object: 'model', context_length: 65536 }] });
    if (route === 'POST /v1/chat/completions') {
      const chunk = (delta, finish) => `data: ${JSON.stringify({ id: 'demo', object: 'chat.completion.chunk', created: 1, model: MODEL, choices: [{ index: 0, delta, finish_reason: finish }] })}\n\n`;
      res.writeHead(200, { 'Content-Type': 'text/event-stream' });
      res.end(chunk({ role: 'assistant', content: 'OK' }, null) + chunk({}, 'stop') + 'data: [DONE]\n\n');
      return;
    }
    if (route !== 'POST /api/chat') { res.writeHead(404).end(); return; }
    const request = JSON.parse(body);
    const messages = request.messages ?? [];
    let step = plan(messages);
    // Summaries (compaction) and other non-stream calls.
    if (request.stream === false) {
      return json({ ...msg({ content: step.content ?? 'Сводка разговора.' }), ...DONE });
    }
    const chunks = [];
    if (step.tool_calls) {
      chunks.push(msg({ tool_calls: step.tool_calls }));
    } else {
      if (step.thinking && request.think === true) {
        for (const piece of step.thinking.match(/.{1,40}(\s|$)/gs) ?? []) chunks.push(msg({ thinking: piece }));
      }
      for (const piece of step.content.match(/[\s\S]{1,60}/g) ?? []) chunks.push(msg({ content: piece }));
    }
    res.writeHead(200, { 'Content-Type': 'application/x-ndjson' });
    for (const c of [...chunks, { ...msg({}), ...DONE }]) {
      res.write(JSON.stringify(c) + '\n');
      await new Promise((r) => setTimeout(r, 15));
    }
    res.end();
  });
  return new Promise((resolve) => server.listen(port, '127.0.0.1', () => resolve(server)));
}

if (process.argv[1] && process.argv[1].endsWith('demo-ollama.mjs')) {
  const server = await startDemoOllama(Number(process.env.PORT ?? 0));
  console.log(`http://127.0.0.1:${server.address().port}`);
}
