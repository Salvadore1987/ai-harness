# ADR-013. Claude Code CLI как движок агента

- **Статус:** принято; решения уточнены итогами spike (шаг 2
  [claude-code-plan.md](../claude-code-plan.md)), см. раздел «Итог spike»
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
  ChatCompletion runTurn(AgentEngineRequest request, ToolGateway tools, TurnOutputPort output)
  void cancel(SessionId sessionId)
  void close(SessionId sessionId)
```

- `AgentEngineRequest` — сессия, рабочий каталог, модель, режим (агент или чат),
  системный промпт `SystemPromptBuilder`, сообщение пользователя, `ProviderState` движка;
- `ToolGateway` — узкий интерфейс над `ToolExecutorPort`: список инструментов и вызов в
  контексте сессии и рабочего каталога хода. Каждый вызов он же отправляет в ленту
  (`onToolCall`/`onToolResult`), поэтому CLI и desktop показывают инструменты как у других
  провайдеров;
- результат — `ChatCompletion`: текст ответа, usage, `ProviderState` движка (`session_id`
  Claude Code), причина завершения (имя `TurnResult` занято DTO результата хода);
- `effort` в запрос не входит: это настройка экземпляра провайдера, движок читает её сам.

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
  --include-partial-messages --tools "" --setting-sources ""
  --settings '{"showThinkingSummaries":true}'
  --strict-mcp-config --mcp-config <файл> --allowedTools "mcp__harness__*"
  --permission-mode dontAsk --system-prompt-file <файл> --model <модель> [--effort <уровень>]
  (--session-id <uuid> | --resume <session_id>) [--bare — только режим api-key]
```

- `--mcp-config` — временный файл с единственным сервером `harness` типа `http`, его адресом и
  заголовком `Authorization: Bearer <токен>`;
- `--verbose` обязателен: без него `-p` с `--output-format stream-json` завершается ошибкой;
- новая сессия запускается с `--session-id`: id выбирает harness, и он известен в
  `ProviderState` до первого события; продолжение — `--resume`, id сессии при этом не меняется;
- сообщение пользователя — строка JSON в stdin:
  `{"type":"user","message":{"role":"user","content":"…"}}`, `content` — строка или список
  блоков. Строка не-JSON в stdin завершает процесс с кодом 1;
- в том же stdin идут управляющие запросы `{"type":"control_request","request_id":"…",
  "request":{"subtype":"…"}}`; ответ — `control_response` с тем же `request_id` в stdout.
  Используются `mcp_status` (п. 11) и `interrupt` (п. 9).

### 3. Инструменты: только инструменты harness

- `--tools ""` выключает все встроенные инструменты Claude Code;
- `--strict-mcp-config` не даёт загрузить MCP-серверы из `~/.claude.json` и `.mcp.json`;
- единственный MCP-сервер — `harness`; он отдаёт инструменты хода из `ToolExecutorPort`
  (выбор `TurnTools`): встроенные инструменты harness и инструменты MCP-серверов, которые
  пользователь подключил к harness.
  Имена и JSON Schema строятся из `ToolSpec` MapStruct-маппером; модель видит их как
  `mcp__harness__<имя>`;
- `--permission-mode dontAsk` и `--allowedTools "mcp__harness__*"`: Claude Code вызывает
  инструменты harness без запросов разрешения. Сейчас harness исполняет инструменты без
  подтверждения при любом провайдере, модель разрешений Claude Code не нужна. Если в harness
  появятся подтверждения — через `--permission-prompt-tool` с инструментом сервера `harness`.
  Без `--allowedTools` режим `dontAsk` отклоняет каждый вызов: модель получает `tool_result` с
  отказом, а `result.permission_denials` перечисляет отклонённые вызовы.

Режим CHAT: без MCP-сервера, `--tools ""`, `--max-turns 1`. Если у сессии есть агенты, MCP-сервер
поднимается и в этом режиме, но только с `agent_run`, а предел в один ход снимается
([ADR-016](ADR-016-agents.md), п. 5).

### 4. MCP-сервер внутри harness

Streamable HTTP-сервер в процессе harness (`infrastructure/out/mcpserver/HarnessMcpServer`), а
не stdio-сервер: stdio-сервер был бы отдельным процессом без сессии, рабочего каталога, памяти
и ленты событий. В процессе harness инструмент исполняется с тем же контекстом, что и в
`ToolLoop`.

Реализация (выбрана в spike): stateless-сервер MCP Java SDK (`McpServer.sync(...)` над
`McpStatelessServerTransport`, `io.modelcontextprotocol.sdk:mcp-core` и `mcp-json-jackson3`,
уже в образе через MCP-клиент Spring AI) и свой транспорт на `com.sun.net.httpserver.HttpServer`
из JDK на виртуальных потоках. Транспорт — около ста строк: проверки из п. 5, `POST` с
JSON-RPC → ответ `application/json`, уведомление → `202`, `GET` (поток SSE) → `405`. SDK
отвечает за протокол: `initialize`, `tools/list`, `tools/call`, проверку входа по JSON Schema.
Spring Boot остаётся без веб-сервера (`WebApplicationType.NONE`).

Транспорт сам обрабатывает `notifications/cancelled` (`params.requestId`): Claude Code шлёт его
при `interrupt` посреди вызова инструмента, а stateless-обработчик SDK уведомление не связывает
с идущим вызовом. В `tools/call` Claude Code передаёт `_meta.claudecode/toolUseId` — id блока
`tool_use` из потока stream-json; по нему вызов на сервере сопоставляется с событием ленты.

Перед `initialize` Claude Code шлёт `server/discover` (протокол `2026-07-28`); сервер отвечает
ошибкой «метод не найден», и клиент переходит на `2025-11-25`.

### 5. Модель угроз локального MCP-сервера

Сервер исполняет shell-команды и пишет файлы от имени пользователя, поэтому до него не должен
дотянуться никто, кроме своего процесса `claude`.

| Угроза | Защита |
|---|---|
| Обращение с другой машины | Сервер слушает только `127.0.0.1` (не `0.0.0.0` и не имя `localhost`, которое может разрешиться в `::1`); соединение не с loopback отклоняется |
| Другой процесс или пользователь той же машины | Случайный порт (`:0`) и случайный Bearer-токен 256 бит (`SecureRandom`) на каждый запуск `claude`; без токена или с чужим — 401 без тела. Сравнение токена за постоянное время |
| Утечка токена | Токен передаётся только в `--mcp-config`; файл конфигурации — временный, права `0600`, удаляется вместе с процессом. Токен не пишется в `harness.log`, лог desktop и сообщения об ошибках. Ответ `mcp_status` от Claude Code содержит заголовки сервера с токеном: управляющие ответы не логируются как есть |
| DNS rebinding из браузера | Проверка заголовка `Host` (`127.0.0.1:<порт>`) и отказ запросам с `Origin`; браузер не знает токена. Claude Code шлёт `Host: 127.0.0.1:<порт>` и не шлёт `Origin` |
| Сервер живёт дольше нужного | Сервер поднимается вместе с процессом `claude` и закрывается, когда процесс завершился или сессия закрыта; новый процесс — новый порт и токен |
| Выход за рабочий каталог | Те же проверки путей и лимиты, что у инструментов в `ToolLoop`: вызов идёт через `ToolExecutorPort` в контексте сессии |

Вне модели угроз: процесс, запущенный от имени того же пользователя и читающий память или
аргументы его процессов, — он и так может запускать что угодно от его имени.

### 6. Системный промпт и изоляция от настроек Claude Code

Системный промпт — промпт `SystemPromptBuilder` (INIT.md, память, skills, правила проекта),
передаётся через `--system-prompt-file` (временный файл, права `0600`). CLAUDE.md, skills,
хуки и плагины самого Claude Code не подмешиваются, иначе один и тот же проект вёл бы себя
по-разному у разных провайдеров.

Изоляция одинакова в обоих режимах авторизации: `--setting-sources ""` (не читать настройки
user, project и local), `--strict-mcp-config`, `--tools ""` и `--system-prompt-file`. Spike
показал, что без `--setting-sources ""` в режиме подписки в ход попадают глобальный
`~/.claude/CLAUDE.md`, хуки `SessionStart` пользовательских плагинов (их вывод модель исполняет
как инструкцию) и skills пользователя; `--system-prompt-file` этого не отключает. С
`--setting-sources ""` модель не видит ни CLAUDE.md (глобального и проектного), ни хуков, ни
пользовательских плагинов и skills, а сервер `harness` из `--mcp-config` подключается.

Claude Code всегда ставит перед промптом из файла строку «You are a Claude agent, built on
Anthropic's Claude Agent SDK.» и добавляет то, что флагами не отключается:

- режим `subscription`: блок `# Environment` (рабочий каталог, платформа, shell, git) и email
  аккаунта подписки;
- режим `api-key` без `--bare`: блок `# Environment`, email нет.

Это данные самого пользователя на его машине; в `usage.md` это записано как известное
ограничение.

- Режим `api-key` добавляет `--bare`: он убирает блок `# Environment`, не читает Keychain и
  OAuth-вход (ход гарантированно идёт по ключу) и не пишет в stderr предупреждение о том, что
  ключ важнее входа Claude.ai. Сервер `harness` из `--mcp-config` с `--bare` подключается.
  `--setting-sources ""` остаётся и здесь: без него `--bare` всё равно загружает плагины
  пользователя.
- Режим `subscription` — без `--bare`: он не читает OAuth-вход («Not logged in»).
- `--safe-mode` не подходит: вместе с настройками он отключает и серверы из `--mcp-config`.

### 7. Авторизация

Настройка экземпляра `auth`:

- `subscription` — вход через `claude /login`; `ANTHROPIC_API_KEY` удаляется из окружения
  дочернего процесса, потому что переменная окружения важнее входа по подписке, и пользователь
  незаметно платил бы по API;
- `api-key` — ключ из хранилища секретов harness (ADR-011) передаётся только в окружение
  процесса `claude` как `ANTHROPIC_API_KEY`, не в аргументах (виден в `ps`); к команде
  добавляется `--bare` (п. 6).

Spike подтвердил: при входе по подписке и заданном `ANTHROPIC_API_KEY` ход идёт по ключу
(`apiKeySource: "ANTHROPIC_API_KEY"` в `system/init`), а в stderr пишется предупреждение.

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
- Отмена хода — управляющий запрос `interrupt` в stdin. Claude Code прерывает ход и посреди
  ответа, и посреди вызова инструмента, отвечает `control_response`, пишет в историю
  `[Request interrupted by user]` и завершает ход событием `result` с `is_error: true`,
  `subtype: error_during_execution`, `terminal_reason: aborted_streaming` или
  `aborted_tools`. Процесс остаётся жив, следующий ход идёт в той же сессии и видит
  прерванный. SIGINT тоже прерывает ход, но после `result` процесс завершается (код 0), поэтому
  не используется; `kill` и сигналы из Java не нужны.
- Прерванный вызов инструмента Claude Code перестаёт ждать, а исполнение на стороне harness
  продолжается. `HarnessMcpServer` при отмене хода прерывает идущие вызовы через `ToolGateway`.
- `Process.destroy()` — при закрытии сессии и выходе harness; закрытие stdin завершает процесс
  штатно (код 0).
- Историю модели ведёт Claude Code. JSONL harness хранит ленту событий для отображения,
  `/resume` и экспорта (ADR-009). Ход Claude Code из истории harness не восстанавливается, и
  перенос сессии между Claude Code и другими провайдерами вне рамок.
- `/compact` пробрасывается в Claude Code как обычное сообщение `/compact`: он сжимает
  историю, отдаёт `system/compact_boundary` с `pre_tokens` и `post_tokens` и `result` с пустым
  текстом. Ход после сжатия видит сводку прежнего разговора.
- `/context` строится по `result`: `usage` и `modelUsage.<модель>` (`contextWindow`,
  `maxOutputTokens`, токены и `costUSD`). Окно модели приходит от Claude Code; окно из
  определения экземпляра — только запасное значение до первого хода. `total_cost_usd`
  выводится как есть.

### 10. Модели

У CLI нет API списка моделей. Каталог — алиасы `fable`, `opus`, `sonnet`, `haiku`, `opus[1m]`,
`sonnet[1m]` и полные id, которые пользователь вписал в определение экземпляра; `--effort` — из
настроек экземпляра.

### 11. Ошибки

- Сначала `is_error` у `result`: ошибка API приходит с `subtype: "success"`, текстом ошибки в
  `result`, `api_error_status` (например, 404) и `terminal_reason: "api_error"`; событие
  `assistant` перед ним несёт `error` (`model_not_found`) и `is_api_error_message`. Затем
  `subtype` (`error_max_turns`, `error_during_execution`, …) → `AgentEngineFailedException` с
  текстом для пользователя. Прерывание по `interrupt` — не ошибка, а отменённый ход;
- `system/api_retry` → сообщение в ленте «повтор N из M» (в spike не воспроизводилось);
- до первого сообщения процесса harness отправляет `mcp_status`: сервер `harness` не в статусе
  `connected` → ход не начинается, `AgentEngineUnavailableException` с полем `error` ответа
  (например, «HTTP 401»). `system/init` приходит только после сообщения пользователя, в начале
  каждого хода, и с отключённым сервером Claude Code всё равно выполняет ход без инструментов;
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
| `--bare` в режиме подписки | Не читает OAuth-вход: «Not logged in» |
| `--safe-mode` для изоляции | Отключает и серверы из `--mcp-config` |
| Отмена через SIGINT | Процесс завершается после прерванного хода; следующий ход — новый процесс с `--resume` |

## Последствия

- В ядре появляются `AgentEnginePort`, `ToolGateway`, `ProviderCapabilities.drivesAgentLoop`,
  два исключения; `AgentLoopService` и `SendMessageService` получают второй путь.
- В инфраструктуре — MCP-сервер harness: первый входящий сетевой интерфейс приложения, только
  на loopback и только на время жизни процесса `claude`.
- Новый модуль `harness-adapter:claudecode` и шаблон «Claude Code» в каталоге шаблонов
  (ADR-011).
- Провайдер работает только там, где установлен `claude`; live-тесты — отдельный тег
  `live-claude-code`.
- `/compact` для этого вида сжимает историю средствами Claude Code, а `/context` берёт окно и
  токены из его `result`.

## Итог spike

Claude Code 2.1.353 (режимы подписки и `api-key`, модели `haiku` и `sonnet`), GraalVM 25,
macOS arm64.
Временный раннер в бинарнике harness: MCP-сервер с инструментами `echo`, `slow` и `fail` и
запуск `claude`. Сценарии гонялись скриптом против этого сервера; события stream-json лежат в
`harness-adapter/claudecode/src/test/resources/claude-code/` (описание — `README.md` там же).

| Вопрос | Ответ |
|---|---|
| Нужен ли `--verbose` | Да: без него `-p` со `--output-format stream-json` завершается ошибкой |
| Формат сообщения в stdin | `{"type":"user","message":{"role":"user","content":…}}`, `content` — строка или список блоков; строка не-JSON завершает процесс с кодом 1 |
| Несколько ходов в одном процессе | Да: следующее сообщение после `result`; `system/init` в начале каждого хода |
| Thinking-дельты | По умолчанию `thinking_delta` пустые, есть только оценка `system/thinking_tokens`. С `--settings '{"showThinkingSummaries":true}'` `thinking_delta` несут текст сводки рассуждений; блок завершает `signature_delta` |
| `--setting-sources ""` | В обоих режимах отключает CLAUDE.md (глобальный и проектный), хуки и плагины пользователя; без него хук плагина подмешивал инструкции в ход. Блок `# Environment` и в подписке email аккаунта Claude Code добавляет всё равно |
| Режим `api-key` | Работает без `--bare` и с ним; ключ из окружения важнее входа по подписке. `--bare` убирает блок `# Environment`, сервер `--mcp-config` подключается; без `--setting-sources ""` `--bare` всё равно загружает плагины пользователя |
| `--safe-mode` | Отключает и серверы `--mcp-config`, не подходит |
| `--allowedTools "mcp__harness__*"` | Работает; без него `dontAsk` отклоняет вызовы (`permission_denials`) |
| `/compact` через stream-json | Работает: `system/compact_boundary` и `result` с пустым текстом |
| `--resume` | Продолжает сессию в новом процессе с тем же `session_id`, в том числе после прерванных ходов |
| Отмена | `control_request` `interrupt` — процесс жив; SIGINT — процесс завершается после `result` |
| Сервер `harness` не подключился | `system/init` и `mcp_status` дают `status: failed`, ход без инструментов всё равно выполняется; `mcp_status` возвращает текст ошибки до первого сообщения |
| Ошибка API | `result` с `subtype: success`, `is_error: true`, `api_error_status`, `terminal_reason: api_error` |
| Окно контекста | `result.modelUsage.<модель>.contextWindow` и `maxOutputTokens` |
| `system/api_retry` | Не воспроизводился; обрабатывается по документации |

Реализации MCP-сервера в native image:

| Вариант | Образ | Старт `--version`¹ | Native |
|---|---|---|---|
| Без сервера (база) | 245,2 МБ | 0,07 с | — |
| MCP SDK + `com.sun.net.httpserver` | 245,7 МБ (+0,5 МБ) | 0,06 с | ✅ без метаданных; сервер стартует за 21 мс (на JVM 420 мс); `initialize`, `tools/list`, `tools/call`, 401, `notifications/cancelled` (403 по `Host` и `Origin` — на JVM) |
| MCP SDK + сервлет-транспорт на Tomcat | 258,5 МБ (+13,3 МБ) | 0,06 с | ❌ `MissingReflectionRegistrationError` при настройке коннектора (`setProperty("address")` → `AbstractProtocol.setAddress`): нужны свои метаданные reflection |

¹ Повторные запуски; первый запуск свежесобранного бинарника у всех вариантов — 2,7–2,9 с
(проверка macOS).

В native также проверены запуск `claude` через `ProcessBuilder`, чтение stdout отдельным потоком
и `kill -INT`: всё работает. Spring AI MCP server не измерялся отдельно: ему нужен тот же
встроенный веб-сервер (Tomcat или Netty), что уже дороже и требует метаданных.

Раннер удалён; зависимости `mcp-core` и `mcp-json-jackson3` модуль инфраструктуры объявит явно
в шаге 4 (сейчас они приходят транзитивно через MCP-клиент Spring AI). `McpSchema.Tool.builder()`
в SDK 2.1.0 помечен устаревшим: шаг 4 использует `Tool.builder(name, mapper, schema)`.
