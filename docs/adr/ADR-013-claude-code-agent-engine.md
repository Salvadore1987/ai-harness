# ADR-013. Claude Code CLI как движок агента

- **Статус:** предложено; принимается после spike (шаг 2
  [claude-code-plan.md](../claude-code-plan.md)), его итоги дополняют раздел «Итог spike»
- **Дата:** 2026-12-19
- **Контекст:** ADR-001, ADR-002, ADR-005, ADR-006, ADR-007, ADR-008, ADR-010, ADR-011,
  [claude-code-plan.md](../claude-code-plan.md), запрос «подключить Claude Code как провайдера
  с инструментами harness (вариант B)»

## Контекст

Все провайдеры harness (Ollama, Claude API, OpenAI-совместимые) устроены одинаково: ядро ведёт
агентный цикл (`ToolLoop`), на каждой итерации вызывает модель через
`LlmProviderAdapters.stream`, получает `tool_use`, исполняет инструмент через
`ToolExecutorPort` и отдаёт результат следующему вызову модели. История хода — в JSONL сессии
harness.

Пользователь хочет работать с моделями через установленный у него Claude Code CLI (`claude`),
в том числе по своей подписке, и при этом сохранить всё, что даёт harness: его инструменты
(файлы, shell, HTTP, память, skills, сохранение ответов, MCP-серверы пользователя), его
системный промпт (INIT.md, память, skills, правила проекта) и ленту событий в CLI и desktop.

`claude -p` — это не вызов модели, а целый агентный ход: Claude Code сам вызывает модель,
сам исполняет инструменты и сам хранит историю (`~/.claude/projects/...`). Вызовы инструментов
наружу как `tool_use`, который ждёт ответа вызывающего, он не отдаёт. Встроить его в `ToolLoop`
как ещё один `LlmProviderAdapters` нельзя.

Рассматривались два варианта:

- **A.** Claude Code со своими встроенными инструментами (Bash, Edit, Read…), harness только
  показывает события. Поведение и инструменты отличаются от остальных провайдеров, память,
  skills и сохранение ответов harness недоступны модели.
- **B.** Встроенные инструменты Claude Code выключены, инструменты harness отдаются ему через
  MCP-сервер, который поднимает сам harness. Выбран этот вариант.

## Решения

### 1. Вид провайдера и движок агента

Новый вид `ProviderKind.CLAUDE_CODE` и модуль `harness-adapter:claudecode` (ADR-005: модуль
видит только ядро). Экземпляр создаётся фабрикой `ClaudeCodeFactory` из определения, как любой
другой (ADR-011): его можно добавить, переименовать, удалить, у него может быть ключ в
хранилище.

Вид объявляет способность `drivesAgentLoop` (новый `ProviderCapabilities` у
`LlmProviderAdapters`). Для такого провайдера ядро не запускает `ToolLoop`, а отдаёт ход целиком
новому порту ядра:

```text
AgentEnginePort
  TurnResult runTurn(AgentEngineRequest request, ToolGateway tools, TurnOutputPort output)
  void cancel(SessionId sessionId)
  void close(SessionId sessionId)
```

- `AgentEngineRequest` — сессия, рабочий каталог, модель, effort, режим (агент или чат),
  системный промпт `SystemPromptBuilder`, сообщение пользователя, `ProviderState` движка;
- `ToolGateway` — узкий интерфейс над `ToolExecutorPort`: список инструментов и вызов в
  контексте сессии и рабочего каталога хода. Каждый вызов он же отправляет в ленту
  (`onToolCall`/`onToolResult`), поэтому CLI и desktop показывают инструменты как у других
  провайдеров;
- `TurnResult` — текст ответа, usage, `ProviderState` движка (`session_id` Claude Code),
  причина завершения.

`AgentLoopService` и `SendMessageService` выбирают путь по `drivesAgentLoop`; путь остальных
провайдеров не меняется. Ошибки — `AgentEngineUnavailableException` (нет `claude`, не вошёл,
MCP-сервер не подключился) и `AgentEngineFailedException` (ход завершился ошибкой).

### 2. Схема процессов

```text
harness (JVM / native)                               claude -p (дочерний процесс)
┌──────────────────────────────────────┐  stdin   ┌──────────────────────────────┐
│ ClaudeCodeEngine ── user message ────┼─────────►│ агентный цикл Claude Code    │
│        ▲                             │  stdout  │  --tools ""  (встроенных нет)│
│        └── stream-json события ──────┼◄─────────│                              │
│                                      │          │                              │
│ HarnessMcpServer (127.0.0.1:<порт>)  │  HTTP    │  mcp__harness__read_file …   │
│   Bearer <токен на запуск> ◄─────────┼──────────┤                              │
│   └─► ToolGateway ─► ToolExecutorPort│          └──────────────────────────────┘
└──────────────────────────────────────┘
```

Команда запуска:

```text
claude -p --input-format stream-json --output-format stream-json --verbose
  --include-partial-messages --tools "" --strict-mcp-config --mcp-config <json>
  --allowedTools "mcp__harness__*" --permission-mode dontAsk
  --system-prompt-file <файл> --model <модель> [--effort <уровень>] [--resume <session_id>]
```

`--mcp-config` — JSON с единственным сервером `harness` типа `http`, его адресом и заголовком
`Authorization: Bearer <токен>`. Нужность `--verbose`, формат сообщения в stdin и работа
`--allowedTools` с `*` проверяются в spike.

### 3. Инструменты: только инструменты harness

- `--tools ""` выключает все встроенные инструменты Claude Code;
- `--strict-mcp-config` не даёт загрузить MCP-серверы из `~/.claude.json` и `.mcp.json`;
- единственный MCP-сервер — `harness`; он отдаёт `ToolExecutorPort.available()`: встроенные
  инструменты harness и инструменты MCP-серверов, которые пользователь подключил к harness.
  Имена и JSON Schema строятся из `ToolSpec` MapStruct-маппером; модель видит их как
  `mcp__harness__<имя>`;
- `--permission-mode dontAsk` и `--allowedTools "mcp__harness__*"`: Claude Code вызывает
  инструменты harness без запросов разрешения. Сейчас harness исполняет инструменты без
  подтверждения при любом провайдере, модель разрешений Claude Code не нужна. Если в harness
  появятся подтверждения — через `--permission-prompt-tool` с инструментом сервера `harness`.

Режим CHAT: без MCP-сервера, `--tools ""`, `--max-turns 1`.

### 4. MCP-сервер внутри harness

Streamable HTTP-сервер в процессе harness (`infrastructure/out/mcpserver/HarnessMcpServer`), а
не stdio-сервер: stdio-сервер был бы отдельным процессом без сессии, рабочего каталога, памяти
и ленты событий. В процессе harness инструмент исполняется с тем же контекстом, что и в
`ToolLoop`.

Реализация выбирается в spike: MCP Java SDK (`io.modelcontextprotocol.sdk`, уже в зависимостях
через MCP-клиент Spring AI) поверх лёгкого HTTP-сервера или MCP-сервер Spring AI на встроенном
веб-сервере. Критерии: работа в native image, прирост образа, время старта `--version`. Harness
сейчас не веб-приложение, и встроенный Tomcat может заметно увеличить образ.

### 5. Модель угроз локального MCP-сервера

Сервер исполняет shell-команды и пишет файлы от имени пользователя, поэтому до него не должен
дотянуться никто, кроме своего процесса `claude`.

| Угроза | Защита |
|---|---|
| Обращение с другой машины | Сервер слушает только `127.0.0.1` (не `0.0.0.0` и не имя `localhost`, которое может разрешиться в `::1`); соединение не с loopback отклоняется |
| Другой процесс или пользователь той же машины | Случайный порт (`:0`) и случайный Bearer-токен 256 бит (`SecureRandom`) на каждый запуск `claude`; без токена или с чужим — 401 без тела. Сравнение токена за постоянное время |
| Утечка токена | Токен передаётся только в `--mcp-config`; файл конфигурации — временный, права `0600`, удаляется после старта процесса или с ним. Токен не пишется в `harness.log`, лог desktop и сообщения об ошибках |
| DNS rebinding из браузера | Проверка заголовка `Host` (`127.0.0.1:<порт>`) и отказ запросам с `Origin`; браузер не знает токена |
| Сервер живёт дольше нужного | Сервер поднимается вместе с процессом `claude` и закрывается, когда процесс завершился или сессия закрыта; новый процесс — новый порт и токен |
| Выход за рабочий каталог | Те же проверки путей и лимиты, что у инструментов в `ToolLoop`: вызов идёт через `ToolExecutorPort` в контексте сессии |

Вне модели угроз: процесс, запущенный от имени того же пользователя и читающий память или
аргументы его процессов, — он и так может запускать что угодно от его имени.

### 6. Системный промпт и изоляция от настроек Claude Code

Системный промпт — промпт `SystemPromptBuilder` (INIT.md, память, skills, правила проекта),
передаётся через `--system-prompt-file` (временный файл, права `0600`). CLAUDE.md, skills,
хуки и плагины самого Claude Code не подмешиваются, иначе один и тот же проект вёл бы себя
по-разному у разных провайдеров.

- Режим `api-key`: `--bare` — без CLAUDE.md, хуков, skills, плагинов и авто-обнаружения MCP.
- Режим `subscription`: `--bare` не читает OAuth-вход подписки, поэтому изоляция — флагами
  `--strict-mcp-config`, `--tools ""`, `--system-prompt-file` и `--setting-sources`. Что именно
  отключает `--setting-sources` (в том числе CLAUDE.md), проверяет spike.

### 7. Авторизация

Настройка экземпляра `auth`:

- `subscription` — вход через `claude /login`; `ANTHROPIC_API_KEY` удаляется из окружения
  дочернего процесса, потому что переменная окружения важнее входа по подписке, и пользователь
  незаметно платил бы по API;
- `api-key` — ключ из хранилища секретов harness (ADR-011) передаётся только в окружение
  процесса `claude` как `ANTHROPIC_API_KEY`, не в аргументах (виден в `ps`).

### 8. Лицензионное ограничение режима подписки

По условиям Anthropic сторонние продукты не предлагают вход через Claude.ai и не работают через
подписки пользователей. Поэтому:

- режим `subscription` — только для личного использования harness его владельцем со своим
  неизменённым `claude`;
- если harness распространяется другим людям, доступен только режим `api-key`;
- harness не реализует вход в Claude.ai сам: вход выполняет пользователь в `claude /login`;
- ограничение пишется в этом ADR, в `usage.md` и в подсказке выбора авторизации в desktop.

### 9. Жизненный цикл процесса, отмена и история

- Один долгоживущий процесс `claude` на сессию harness (`--input-format stream-json`): следующее
  сообщение пишется в stdin после события `result`. Старт процесса и подключение MCP не
  повторяются на каждом ходу.
- После перезапуска harness, смены модели или падения процесса — новый процесс с
  `--resume <session_id>`; `session_id` хранится в `ProviderState` сессии harness.
- Отмена хода — `SIGINT` процессу (`kill -INT <pid>`, в Java нет API для SIGINT): Claude Code
  прерывает ход и сохраняет сессию. `Process.destroy()` (SIGTERM) — только при закрытии
  сессии и выходе harness.
- Историю модели ведёт Claude Code. JSONL harness хранит ленту событий для отображения,
  `/resume` и экспорта (ADR-009). Ход Claude Code из истории harness не восстанавливается, и
  перенос сессии между Claude Code и другими провайдерами вне рамок.
- `/compact` для этого вида — понятная ошибка «контекстом управляет Claude Code» (или проброс
  `/compact`, если spike покажет, что stream-json его принимает). `/context` строится по `usage`
  и `modelUsage` события `result`; окно модели — из конфигурации экземпляра; `total_cost_usd`
  выводится как есть.

### 10. Модели

У CLI нет API списка моделей. Каталог — алиасы `opus`, `sonnet`, `haiku`, `opus[1m]`,
`sonnet[1m]` и полные id, которые пользователь вписал в определение экземпляра; `--effort` — из
настроек экземпляра.

### 11. Ошибки

- Сначала `is_error` у `result` (ошибка API приходит с `subtype: "success"`), затем `subtype`
  (`error_max_turns`, `error_during_execution`, …) → `AgentEngineFailedException` с текстом
  для пользователя;
- `system/api_retry` → сообщение в ленте «повтор N из M»;
- `mcp_servers` события `system/init` проверяется: сервер `harness` не в статусе `connected` →
  ход не начинается, `AgentEngineUnavailableException`;
- процесс завершился без `result` → ошибка с последними строками stderr (stderr целиком — в
  `harness.log`).

### 12. Поиск `claude`

Путь из определения экземпляра или `PATH` login-shell (как `login-env.ts` в desktop: desktop
запускается не из терминала и не видит `PATH` shell). При добавлении провайдера и в
`isAvailable` выполняется `claude --version`.

## Вне рамок

Встроенные инструменты Claude Code (Bash, Edit, Task, WebSearch), его subagents, хуки, плагины
и skills; Agent SDK вместо CLI; подтверждение вызовов инструментов пользователем; перенос
сессии между Claude Code и другими провайдерами; запуск через Bedrock, Vertex и Foundry; учёт
стоимости, кроме вывода `total_cost_usd` в `/context`.

## Рассмотренные альтернативы

| Вариант | Почему нет |
|---|---|
| A: встроенные инструменты Claude Code | Другие инструменты и поведение, чем у остальных провайдеров; память, skills и сохранение ответов harness недоступны модели |
| `claude -p` на каждый вызов модели внутри `ToolLoop` | Claude Code не отдаёт `tool_use` наружу и ждать результата не умеет; каждый вызов — новый процесс и подключение MCP |
| Claude Agent SDK (TypeScript/Python) | Ещё один рантайм рядом с JVM/native; desktop и CLI должны работать без Node |
| stdio MCP-сервер отдельным процессом | Нет доступа к сессии, рабочему каталогу, памяти и ленте событий; понадобился бы ещё один канал к harness |
| Процесс `claude` на каждый ход | Старт и подключение MCP на каждом ходу; `--resume` всё равно нужен |
| `--bare` и в режиме подписки | `--bare` не читает OAuth-вход подписки |

## Последствия

- В ядре появляются `AgentEnginePort`, `ToolGateway`, `ProviderCapabilities.drivesAgentLoop`,
  два исключения; `AgentLoopService` и `SendMessageService` получают второй путь.
- В инфраструктуре — MCP-сервер harness: первый входящий сетевой интерфейс приложения, только
  на loopback и только на время жизни процесса `claude`.
- Новый модуль `harness-adapter:claudecode` и шаблон «Claude Code» в каталоге шаблонов
  (ADR-011).
- Провайдер работает только там, где установлен `claude`; live-тесты — отдельный тег
  `live-claude-code`.
- `/compact` и часть `/context` для этого вида ведут себя иначе, чем у остальных провайдеров.

## Итог spike

Заполняется в шаге 2: события stream-json, ответы на открытые вопросы (`--verbose`, формат
stdin, thinking-дельты, `--setting-sources`, `/compact`, `--allowedTools` с `*`), выбранная
реализация MCP-сервера, размер native image и время старта.
