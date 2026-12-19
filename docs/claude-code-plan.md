# План: Claude Code CLI как движок агента с инструментами harness (вариант B)

Решения этого плана — [ADR-013](adr/ADR-013-claude-code-agent-engine.md). Архитектурные
решения — [ADR-001](adr/ADR-001-architecture.md), native image —
[ADR-002](adr/ADR-002-native-image.md), модули провайдеров —
[ADR-005](adr/ADR-005-llm-adapter-modules.md), провайдеры в runtime —
[ADR-006](adr/ADR-006-runtime-llm-providers.md), протокол desktop —
[ADR-007](adr/ADR-007-desktop-stdio-json-rpc.md). Общие правила и Definition of Done — как в
[implementation-plan.md](implementation-plan.md). Выполненные задачи отмечаются ✅.

**Зависит от** [custom-providers-plan.md](custom-providers-plan.md) (шаги 3–6: `ProviderId`,
`ProviderKind`, фабрики провайдеров, `providers.json`). Claude Code — ещё один вид провайдера
(`ProviderKind.CLAUDE_CODE`), который добавляется в настройках как любой другой.

## Цель

Пользователь выбирает провайдера вида «Claude Code» и работает с ним в CLI и desktop так же,
как с Ollama или Claude API: те же инструменты harness (файлы, shell, HTTP, память, skills,
сохранение ответов, MCP-серверы пользователя), тот же системный промпт (INIT.md, память,
skills), та же лента событий. Модель и агентный цикл выполняет установленный `claude`
(Claude Code CLI). Встроенные инструменты Claude Code отключены, а инструменты harness он
вызывает через MCP-сервер, который поднимает сам harness.

## Как это работает

```text
harness (JVM / native)                               claude -p (дочерний процесс)
┌──────────────────────────────────────┐  stdin   ┌──────────────────────────────┐
│ ClaudeCodeEngine ── user message ────┼─────────►│ агентный цикл Claude Code    │
│        ▲                             │  stdout  │  --tools ""  (встроенных нет)│
│        └── stream-json события ──────┼◄─────────│                              │
│                                      │          │                              │
│ HarnessMcpServer (127.0.0.1:<порт>)  │  HTTP    │  mcp__harness__read_file …   │
│   Bearer <токен на запуск> ◄─────────┼──────────┤                              │
│   └─► ToolExecutorPort + TurnOutput  │          └──────────────────────────────┘
└──────────────────────────────────────┘
```

Команда запуска (проверена в spike, шаг 2; подробности — ADR-013, п. 2):

```text
claude -p --input-format stream-json --output-format stream-json --verbose
  --include-partial-messages --tools "" --setting-sources ""
  --settings '{"showThinkingSummaries":true}'
  --strict-mcp-config --mcp-config <файл> --allowedTools "mcp__harness__*"
  --permission-mode dontAsk --system-prompt-file <файл> --model <модель> [--effort <уровень>]
  (--session-id <uuid> | --resume <session_id>) [--bare — только режим api-key]
```

## Решения

| Вопрос | Решение | Почему |
|---|---|---|
| Место в архитектуре | Новый вид провайдера `CLAUDE_CODE` в модуле `harness-adapter:claudecode`. Кроме чата, вид объявляет способность `drivesAgentLoop`: агентный ход целиком отдаётся новому порту ядра `AgentEnginePort`, а не `ToolLoop` | `LlmProviderAdapters.stream` — один вызов модели, а Claude Code делает весь ход сам: tool_use наружу не отдаёт, инструменты вызывает через MCP |
| Инструменты | Встроенные инструменты Claude Code выключены (`--tools ""`), MCP-серверы из `~/.claude.json` и `.mcp.json` не загружаются (`--strict-mcp-config`). Единственный сервер — `harness`, он отдаёт `ToolExecutorPort.available()` (встроенные инструменты harness и инструменты MCP-серверов пользователя) | Те же инструменты, что с Ollama и Claude API; поведение одно во всех провайдерах |
| Транспорт MCP | Streamable HTTP внутри процесса harness на `127.0.0.1`, случайный порт, случайный Bearer-токен на каждый запуск `claude` | Инструменты исполняются в процессе harness: сессия, рабочий каталог, память и лента событий доступны напрямую. stdio-сервер был бы отдельным процессом без контекста сессии |
| Реализация MCP-сервера | Stateless-сервер MCP Java SDK и свой транспорт на `com.sun.net.httpserver` из JDK; транспорт сам обрабатывает `notifications/cancelled` | Spike: без метаданных работает в native, образ почти не растёт; Tomcat — +12,8 МБ к варианту на JDK и падает в native без своих метаданных |
| Разрешения | `--permission-mode dontAsk` + `--allowedTools "mcp__harness__*"`: Claude Code вызывает только инструменты harness и ни о чём не спрашивает | Сейчас harness выполняет инструменты без подтверждения при любом провайдере; модель разрешений Claude Code не нужна. Если в harness появятся подтверждения — подключить `--permission-prompt-tool` |
| Режим CHAT | Без MCP-сервера, `--tools ""`, `--max-turns 1` | Чат без инструментов, как у других провайдеров |
| Системный промпт | `--system-prompt-file` с промптом `SystemPromptBuilder` harness (INIT.md, память, skills, правила проекта) | Одинаковый контекст во всех провайдерах; CLAUDE.md и skills самого Claude Code не подмешиваются |
| Изоляция от настроек Claude Code | В обоих режимах авторизации `--setting-sources ""`, `--strict-mcp-config`, `--tools ""`, `--system-prompt-file`; в режиме `api-key` ещё `--bare`; `--safe-mode` не используется | Spike: без `--setting-sources ""` в ход попадают глобальный CLAUDE.md и хуки плагинов пользователя; `--bare` убирает блок окружения, но не читает OAuth-вход подписки; `--safe-mode` отключает `--mcp-config`. В подписке Claude Code всегда добавляет окружение и email аккаунта |
| Авторизация | Настройка экземпляра `auth`: `subscription` (вход через `claude /login`, переменная `ANTHROPIC_API_KEY` удаляется из окружения дочернего процесса) или `api-key` (ключ из хранилища секретов harness передаётся в `ANTHROPIC_API_KEY` процесса) | В окружении `ANTHROPIC_API_KEY` важнее входа по подписке; без явного выбора легко платить не тем способом |
| Лицензия | Подписку можно использовать только при личном использовании своего неизменённого `claude`. Для распространения harness другим людям — только режим `api-key`. Это пишется в ADR, `usage.md` и подсказке в UI | Условия Anthropic (legal-and-compliance): сторонние продукты не предлагают вход Claude.ai и не ходят через подписки пользователей |
| Жизненный цикл процесса | Один долгоживущий процесс `claude` на сессию harness (`--input-format stream-json`): следующее сообщение — после события `result`. Новая сессия — `--session-id <uuid>` от harness; после перезапуска harness или смены модели — новый процесс с `--resume <session_id>` | Не тратить время на старт и подключение MCP каждый ход |
| Отмена хода | Управляющий запрос `{"type":"control_request","request":{"subtype":"interrupt"}}` в stdin: ход завершается `result` с `error_during_execution`, процесс жив. `Process.destroy()` — только при закрытии сессии | Spike: после SIGINT процесс завершается, а `interrupt` прерывает и текст, и вызов инструмента без потери процесса |
| История | Историю модели ведёт Claude Code (`~/.claude/projects/...`); harness хранит в своей JSONL ленту событий для отображения и экспорта, а `session_id` Claude Code — в `ProviderState` | Ход Claude Code нельзя восстановить из истории harness |
| Компакция и контекст | `/compact` пробрасывается в Claude Code (`system/compact_boundary`). `/context` — по `usage` и `modelUsage` из `result`, окно — `modelUsage.<модель>.contextWindow`; окно из конфигурации экземпляра — запасное | Spike: stream-json принимает `/compact`, `result` отдаёт окно модели |
| Модели | Фиксированный список алиасов (`fable`, `opus`, `sonnet`, `haiku`, `opus[1m]`, `sonnet[1m]`) плюс полные id, которые пользователь вписал в конфигурацию; `--effort` из настроек | У CLI нет API списка моделей |
| Ошибки | Сначала `is_error` у `result` (ошибка API приходит с `subtype: "success"`), затем `subtype` (`error_max_turns`, `error_during_execution`, …); `system/api_retry` → сообщение «повтор N из M»; до первого сообщения — управляющий запрос `mcp_status`: сервер `harness` не подключился → ход не начинается | Иначе ошибки авторизации и лимитов выглядят как пустой ответ; `system/init` приходит только после сообщения, и без сервера Claude Code всё равно выполняет ход |
| Поиск `claude` | Путь из конфигурации экземпляра или `PATH` login-shell (как `login-env.ts` в desktop); проверка версии `claude --version` при добавлении провайдера | Desktop запускается не из терминала и не видит `PATH` shell |

## Вне рамок

Встроенные инструменты Claude Code (Bash, Edit, Task, WebSearch), его subagents, хуки, плагины
и skills; Agent SDK вместо CLI; подтверждение вызовов инструментов пользователем; перенос сессии
между Claude Code и другими провайдерами; запуск через Bedrock/Vertex/Foundry; учёт стоимости
кроме вывода `total_cost_usd` в `/context`.

## Задачи

1. ✅ **ADR-013 «Claude Code CLI как движок агента».** Решения из таблицы, схема процессов, модель
   угроз локального MCP-сервера (только `127.0.0.1`, токен на запуск, сервер живёт только пока
   жив процесс `claude`), лицензионное ограничение режима подписки.
   *Итог:* [ADR-013](adr/ADR-013-claude-code-agent-engine.md) в статусе «предложено» (номер 012
   занят ADR про RAG); принимается после spike, его итоги — в раздел «Итог spike».
2. ✅ **Spike.** Временный раннер, ничего в основном коде:
   - запустить `claude` с командой выше против временного MCP-сервера и снять реальные события
     stream-json в fixtures: `system/init`, `stream_event` (текст и thinking), `assistant` с
     `tool_use` для MCP-инструмента, `user` с `tool_result`, `result`; несколько ходов в одном
     процессе; `SIGINT` посреди хода; `--resume`;
   - проверить то, чего нет в документации: нужен ли `--verbose`, точный формат сообщения в
     stdin, как приходят thinking-дельты, отключает ли `--setting-sources` CLAUDE.md в режиме
     подписки, принимает ли stream-json `/compact`, работает ли `--allowedTools` с `*`;
   - выбрать реализацию MCP-сервера (см. таблицу) и проверить её в native image: размер
     образа, старт `--version`, запуск дочернего процесса и `kill -INT`.
   Итог — в ADR-013, fixtures — в тестовые ресурсы модуля.
   *Итог:* [ADR-013](adr/ADR-013-claude-code-agent-engine.md) принят, раздел «Итог spike»;
   fixtures — `harness-adapter/claudecode/src/test/resources/claude-code/`. Решения уточнены:
   `--setting-sources ""` обязателен (иначе в ход попадают глобальный CLAUDE.md и хуки
   плагинов), в режиме `api-key` добавляется `--bare` (проверен с ключом из окружения),
   отмена — `control_request` `interrupt` вместо SIGINT (после SIGINT процесс
   завершается), `/compact` пробрасывается, сервер `harness` проверяется запросом `mcp_status`,
   thinking — через `showThinkingSummaries`. MCP-сервер — MCP Java SDK на
   `com.sun.net.httpserver`: образ +0,5 МБ, старт не изменился; Tomcat — +12,8 МБ к нему и
   не работает в native без своих метаданных.
3. ✅ **Ядро: движок агента.** `ProviderKind.CLAUDE_CODE`; `ProviderCapabilities.drivesAgentLoop`;
   порт `AgentEnginePort` (`runTurn(AgentEngineRequest, ToolGateway, TurnOutputPort)` →
   `TurnResult`, `cancel`, `close(sessionId)`); `ToolGateway` — узкий интерфейс над
   `ToolExecutorPort`, который также отправляет `onToolCall`/`onToolResult` в ленту.
   `AgentLoopService` и `SendMessageService` при `drivesAgentLoop` отдают ход движку, иначе
   работают как сейчас. `ProviderState` хранит `session_id` движка. Исключения
   `AgentEngineUnavailableException`, `AgentEngineFailedException`. Unit-тесты на фейке движка.
   *Итог:* `LlmProviderAdapters` получил `capabilities()` и `agentEngine()` (по умолчанию —
   обычный провайдер без движка), `ProviderInfo` — поле `capabilities`. `runTurn` возвращает
   `ChatCompletion` (текст, статус, usage, `ProviderState` движка): имя `TurnResult` занято
   DTO результата хода. Путь движка — `AgentEngineTurn`: системный промпт
   `SystemPromptBuilder`, состояние движка из последнего ответа того же провайдера в истории,
   `TurnToolGateway` (неизвестный инструмент и вызов после отмены — ошибка без исполнения);
   история harness хранит сообщение пользователя, каждый вызов с результатом и ответ с
   `ProviderState`; сообщение пользователя пишется при первом вызове или в конце хода, так
   что ход, упавший до начала, историю не меняет; автокомпакции нет — сжимает движок. Чат
   уходит в движок без инструментов. `CancelTurnService` вызывает `AgentEnginePort.cancel`.
   В инфраструктуре — `RoutingAgentEngineAdapter` (ход — движку провайдера, отмена — движку
   идущего хода сессии, `close` — всем движкам), коды ошибок `500005`/`500006`, ветки
   `CLAUDE_CODE` в сообщениях об ошибках CLI и RPC. `effort` в запрос не входит — берётся из
   настроек экземпляра (шаг 6); вызовы `close(sessionId)` из жизненного цикла сессии —
   вместе с процессом (шаги 5, 7).
4. ✅ **MCP-сервер harness.** `infrastructure/out/mcpserver/HarnessMcpServer`: Streamable HTTP на
   `127.0.0.1:0`, проверка Bearer-токена, список инструментов из `ToolExecutorPort.available()`
   (имена и JSON Schema через MapStruct из `ToolSpec`), вызов → `ToolGateway` в контексте
   сессии и рабочего каталога хода; `notifications/cancelled` прерывает идущий вызов. Сервер
   поднимается на запуск движка и закрывается с ним. Тесты MCP-клиентом Spring AI: список,
   вызов, ошибка инструмента, отмена, неверный токен → 401, чужой `Host` или `Origin` → 403.
   *Итог:* порт ядра `ToolServerPort.start(List<ToolSpec>)` → `ToolServer` (`endpoint`,
   `bearerToken`, `bind(ToolGateway)`, `unbind`, `close`): сервер живёт столько же, сколько
   процесс `claude`, а каждый ход привязывает к нему свой `ToolGateway`; вызов без хода —
   ошибка без исполнения, `unbind` и `close` прерывают идущие вызовы. Список инструментов
   задаёт тот, кто запускает сервер (движок передаёт инструменты хода из `TurnTools`), а не
   весь `ToolExecutorPort.available()`: так модель не видит инструментов памяти при
   выключенной памяти. Реализация — `infrastructure/out/mcpserver`: `HarnessMcpServer`
   (stateless-сервер MCP Java SDK, `immediateExecution`, чтобы вызов шёл на потоке запроса),
   `LoopbackMcpTransport` на `com.sun.net.httpserver` с виртуальными потоками (`127.0.0.1:0`,
   `Host`/`Origin` → 403, Bearer-токен 256 бит со сравнением за постоянное время → 401,
   `GET` → 405, `notifications/cancelled` прерывает поток запроса), `HarnessMcpServerFactory`,
   MapStruct-маппер `HarnessMcpMapper` (схема через `Tool.builder(name, mapper, schema)`, id
   вызова из `_meta.claudecode/toolUseId`). Зависимости `mcp-core` и `mcp-json-jackson3`
   объявлены явно. Тесты — MCP-клиентом Java SDK (на нём построен клиент Spring AI) и
   «сырым» HTTP: список, вызов, ошибка, вызов без хода, отмена уведомлением и `unbind`,
   401 без токена и с чужим, 403 по `Host` и `Origin`, 405, освобождение порта. Native-сборка
   проверяется в приёмке (шаг 9).

5. ✅ **Модуль `harness-adapter:claudecode`: процесс и протокол.** `ClaudeCodeProcess` (сборка
   команды, окружение по режиму авторизации, временный файл системного промпта с правами
   `0600`, чтение stdout отдельным потоком, stderr в `harness.log`), `StreamJsonReader` и DTO
   событий (Jackson, MapStruct в модель ядра), `ClaudeCodeEngine` (реализация
   `AgentEnginePort`: один процесс на сессию, очередь ходов, `result` → `TurnResult`,
   `control_request` `interrupt` на отмену, `mcp_status` до первого хода, `--resume` после
   перезапуска). Тесты на fixtures из шага 2 и на поддельном
   исполняемом файле `claude` (скрипт, который проигрывает fixtures).
   *Итог:* модуль подключён в `settings.gradle.kts` (в bootstrap — вместе с фабрикой, шаг 6).
   Пакеты: `config` (`ClaudeCodeSettings`: путь, `auth`, ключ, `effort`, `maxTurns`, таймаут
   старта; ключ не попадает в `toString`), `dto` (Jackson-записи `result`, usage,
   `mcp_status`), `protocol` (`StreamJsonReader` — строки stdout в `StreamEvent`, лишнее и
   не-JSON пропускается; `StreamJsonWriter` — сообщение, управляющий запрос, файл
   `--mcp-config`), `process` (`ClaudeCodeCommand` — аргументы и окружение по режиму
   авторизации; `ClaudeCodeProcess` — личный временный каталог `0700` с файлами `0600`,
   stdout в очередь событий отдельным потоком, stderr в лог и хвост для ошибок), `mapper`
   (MapStruct: usage → `TokenUsage` по последнему запросу хода, итог → `ChatCompletion`),
   `engine` (`ClaudeCodeEngine`). Движок: процесс на сессию harness, ходы сессии по очереди;
   `--session-id` (UUIDv7) для новой сессии, `--resume` по `ProviderState`; у агентного
   процесса свой MCP-сервер, до первого хода — `mcp_status`, сервер `harness` не
   `connected` или нет ответа за таймаут → `AgentEngineUnavailableException`. Новый процесс с
   `--resume` — если у хода другие модель, режим, каталог, системный промпт или набор
   инструментов (Claude Code читает их только при старте). Отмена — `interrupt`, ход
   `CANCELLED` с уже полученным текстом, процесс жив. `is_error` → `AgentEngineFailedException`
   с текстом и HTTP-статусом, процесс остаётся; процесс завершился посреди хода — ошибка с
   хвостом stderr, следующий ход стартует заново. Thinking показывается только при
   включённом режиме размышлений; `system/api_retry` пишется в лог (канала статусов в ленте
   нет). Тесты: разбор всех fixtures, команда и окружение, маппер и 13 сценариев движка на
   поддельном `claude` (shell-скрипт проигрывает fixtures по строкам stdin и записывает
   аргументы, окружение и stdin): три хода в одном процессе, `--resume`, `api-key`, отказ и
   молчание сервера `harness`, выход при старте и посреди хода, ошибка API, чат, отмена,
   перезапуск при смене модели, закрытие сессии.

6. ✅ **Фабрика и настройки экземпляра.** `ClaudeCodeFactory` для реестра из
   custom-providers-plan: определение экземпляра — путь к `claude`, `auth`
   (`subscription`/`api-key`), модель по умолчанию, `effort`, `maxTurns`, окна моделей.
   Доступность: `claude --version` выполняется, для `api-key` ключ есть в хранилище. Каталог
   моделей из таблицы решений. Шаблон «Claude Code» в каталоге шаблонов.
   *Итог и отличия от плана:* у определения провайдера не было места для настроек одного вида,
   поэтому в ядре появились **опции вида**: шаблон объявляет `ProviderOption` (имя, тип
   `TEXT`/`CHOICE`/`POSITIVE_INTEGER`, варианты `ProviderOptionChoice`, значение по умолчанию),
   а `ProviderSettings`, `ProviderDefinition`, `ProviderDraft` и результаты use case'ов несут
   `options` (имя → значение). Ядро проверяет значения (`Problem.OPTIONS`, `200007`: нет такой
   опции, значение не подходит), хранит только отличные от шаблона, дополняет их значениями по
   умолчанию; вариант с `requiresKey` делает ключ обязательным (`api-key` без ключа →
   `KEY_REQUIRED`). Черновик без опций (`null`) сохраняет опции хранимого провайдера того же
   шаблона — так CLI и RPC, ещё не знающие опций (шаги 7–8), не стирают их при изменении.
   `providers.json` пишет `options`; запись без них читается как без опций. Модуль подключён в
   `harness-bootstrap`. Шаблон `claude-code`: модель по умолчанию `opus` (позже `fable`), алиасы `opus`,
   `sonnet`, `haiku`, `opus[1m]`, `sonnet[1m]` с окном 1M (у всех текущих моделей Claude, как
   в шаблоне Claude API), ключ не обязателен, адрес — `https://api.anthropic.com`; опции
   `executable`, `auth` (`subscription` по умолчанию, `api-key` требует ключ), `effort`
   (`low`…`max`), `maxTurns`. Адрес, отличный от адреса Claude API, и заголовки определения
   уходят в процесс как `ANTHROPIC_BASE_URL` и `ANTHROPIC_CUSTOM_HEADERS` (раньше они бы
   молча игнорировались). `ClaudeInstallation`: заданный путь (с `~/`) берётся как есть, иначе
   `PATH` harness, затем `$SHELL -l -c 'command -v claude'` (последняя строка вывода);
   `claude --version` с таймаутом 10 с. `ClaudeCodeProviderAdapters` при создании ничего не
   запускает: доступность проверяется при первом `isAvailable` (найденный `claude` запоминается,
   неудача перепроверяется через 30 с), движок создаётся с первым ходом, без `claude` или без
   ключа в `api-key` ход падает с `AgentEngineUnavailableException`. `listModels` — модели
   определения и модель по умолчанию (у CLI нет списка), окно — из определения, иначе запасное
   200 000 (настоящее приходит в `result`). `stream` (одиночный запрос: проверка провайдера,
   сжатие) — chat-ход Claude Code в своей сессии, которая закрывается после ответа; системные
   сообщения становятся системным промптом, история из нескольких сообщений уходит одной
   расшифровкой. Общие настройки всех провайдеров вида — свойства модуля
   `harness.claude-code.*` (`ClaudeCodeProperties`, проверяются при старте): `startup-timeout`
   (`HARNESS_CLAUDE_CODE_STARTUP_TIMEOUT`, 30 с — подключение MCP-сервера harness),
   `command-timeout` (`HARNESS_CLAUDE_CODE_COMMAND_TIMEOUT`, 10 с — `claude --version` и
   login-shell), `recheck-after` (`HARNESS_CLAUDE_CODE_RECHECK_AFTER`, 30 с — повторный поиск
   ненайденного `claude`), `fallback-context-length`
   (`HARNESS_CLAUDE_CODE_FALLBACK_CONTEXT_LENGTH`, 200 000; запасное окно экземпляра важнее).
   Тестов 1051 (`ProviderConfigurationServicesTest` +13, `JsonProviderDefinitionAdapterTest`
   +2, `ClaudeInstallationTest` 9, `ClaudeCodeFactoryTest` 7, `ClaudeCodeProviderAdaptersTest`
   13 на поддельном `claude`, значения свойств из `application.yml` в `HarnessApplicationIT`);
   `clean check` зелёный.
   Native-сборка с модулем и вызовы настоящего `claude` — в приёмке (шаг 9).
7. ✅ **CLI и RPC.** `/provider claude-code` и `harness providers add --preset claude-code`;
   `/compact` и `/ps` для этого вида — понятные сообщения; `/context` показывает данные
   `result`. RPC без новых методов: тот же `turn.*` поток событий; `provider.test` для
   этого вида запускает пробный ход. Обработчики ошибок в `handlers/`.
   *Итог и отличия от плана:* `/compact` для этого вида не «понятное сообщение», а настоящее
   сжатие: `AgentEnginePort` получил `compact` и `usage` (по умолчанию «не сжато» и пусто),
   `CompactSessionService` для провайдера-движка отдаёт `/compact` в сессию Claude Code (в
   живой процесс или в процесс с `--resume` без инструментов), история harness остаётся как
   есть; сессия, которой Claude Code ещё не знает, не сжимается. До/после берутся из
   `compact_boundary`. `/context` для провайдера-движка показывает данные последнего `result`:
   токены запроса, окно и `maxOutputTokens` из `modelUsage` (модель — самая дорогая в ходе),
   стоимость, накопленную с запуска harness (`EngineUsage` в памяти движка, после сжатия
   токены — `post_tokens`); до первого хода и после смены провайдера — прежняя оценка.
   `ContextUsageResult` и RPC `ContextUsageDto` получили `engine` (`null` — оценка harness).
   `/ps` и `/stop` для Claude Code объясняют, что модель запускает `claude`, а не harness
   (вид берётся из списка провайдеров). Сообщение «нечего сжимать» стало общим: «история ещё
   короткая». В CLI у `providers add/edit` появились `--option ИМЯ=ЗНАЧЕНИЕ` и
   `--remove-option ИМЯ`; интерактивный `add` спрашивает опции-выбор (Enter — по умолчанию),
   ключ спрашивает, только если шаблон или выбранный вариант его требует (для подписки — не
   спрашивает), и после добавления Claude Code с подпиской печатает подсказку про лицензию и
   переход на `auth=api-key`. RPC: опции в `ProviderDraftDto` (`null` — сохранить хранимые),
   `ProviderDefinitionDto`, `ProviderOverridesDto`, `ProviderPresetDto` (`ProviderOptionDto`,
   `ProviderOptionChoiceDto`, тип на проводе `text`/`choice`/`positive-integer`), вид
   `claude-code` в `protocol.ts`; новые DTO в `NativeHintsConfig`. `provider.test` уже шёл
   через `stream` (пробный chat-ход из шага 6); ошибки движка там стали понятными
   (`FAILED` с «the agent engine did not start …» / «the trial turn failed …»). Обработчики
   `AgentEngineErrorHandler` и `RpcAgentEngineErrorHandler` в `handlers/` (500005/500006): для
   Claude Code — что проверить (`claude --version`, `claude /login`, ключ, путь через
   `--option executable=`). Форма опций в десктопе — шаг 8. Тестов 1080
   (`ContextServicesTest` +5, `ClaudeCodeEngineTest` +4 на записях `multi-turn-tools` и
   `resume-compact`, `RoutingAgentEngineAdapterTest` +2, CLI +6, обработчики +6, RPC-мапперы
   +4, `FactoryProviderConnectionAdapterTest` +2); `clean check` и проверки десктопа зелёные.
8. ✅ **Desktop.** Шаблон «Claude Code» в форме добавления провайдера: путь к `claude` с кнопкой
   «Найти», выбор авторизации с подсказкой про лицензию, проверка версии. В ленте хода вызовы
   инструментов отображаются как у других провайдеров. e2e на поддельном `claude`.
   *Итог и отличия от плана:* форма провайдера показывает опции вида из шаблона в общем виде
   (`choice` — список, `text` и `positive-integer` — поле; подписи известных опций по-русски,
   незнакомые — по имени) и отправляет в черновике полный набор своих значений (пустые — по
   шаблону); при изменении форма начинается со своих опций провайдера. Поле ключа учитывает
   вариант с `requiresKey`: для подписки — «не нужен для входа по подписке», для `api-key` —
   «обязателен». У `auth=subscription` — подсказка про лицензию (ADR-013, п. 8). Путь к `claude`
   ищет и проверяет main-процесс, а не harness (RPC без новых методов): IPC
   `claude-code:locate` (`src/main/claude-code.ts`) — заданный путь с `~/`, иначе `PATH`
   окружения harness, затем `command -v claude` login shell, как `ClaudeInstallation`; затем
   `claude --version` с таймаутом 10 с. «Найти» с пустым полем подставляет найденный путь и
   показывает версию, с заполненным — проверяет его. Лента хода не менялась: инструменты
   приходят через шлюз harness теми же событиями. e2e на поддельном `claude`
   (`e2e/fake-claude.ts`, Node-скрипт: `--version`, ответ на `mcp_status`, `system/init`,
   `text_delta`, `result`, вызов `read_file` через MCP-сервер из `--mcp-config`): добавление в
   настройках, «Найти», проверка подключения, переключение, агентный ход с карточкой
   `read_file`. e2e нашёл ошибку native-сборки: в образе не было reflection-метаданных записей
   stream-json, `result` не читался, и ход падал с «claude exited before the turn ended» —
   `ClaudeCodeNativeHints` регистрирует `ResultEventDto` и `McpStatusDto` с компонентами
   (`ClaudeCodeNativeHintsTest`). Тестов десктопа 267 (+6: поиск `claude` 4, форма 2), e2e
   13 (+1); Java — `ClaudeCodeNativeHintsTest` +1.
9. ✅ **Документация и приёмка.** `usage.md`, `run.md`, `desktop.md`, README, PDF-руководства;
   строка M9 в `implementation-plan.md`. Live IT с тегом `live-claude-code` (нужен
   установленный и авторизованный `claude`). Definition of Done: `clean check`, live,
   native smoke; ручной сценарий в CLI и desktop: агентный ход с `read_file` и `run_shell`,
   отмена посреди хода, перезапуск harness и продолжение сессии, сохранение ответа в память.
   *Итог и отличия от плана:* инструмент shell в harness называется `run_command`, сценарии
   проверяют его. `ClaudeCodeLiveIT` (`harness-bootstrap`, тег `live-claude-code`, исключён
   по умолчанию; пропускается без `claude` в `PATH`) ведёт `harness serve --stdio`, как
   desktop: ход с `read_file` и `run_command`, `memory_save` в `memory.jsonl`, `turn.cancel`
   посреди `sleep 60` (статус `cancelled`), `shutdown`, новый процесс, `session.resume` и ход,
   который помнит маркер первого хода (`--resume`). Модель `HARNESS_CLAUDE_CODE_MODEL`
   (`haiku`), вход по подписке или `HARNESS_CLAUDE_CODE_AUTH=api-key`;
   `HARNESS_CLAUDE_CODE_LIVE_BINARY` запускает другой бинарник — сценарий пройден и на JVM, и
   на native. Live нашёл ошибку движка: `claude` отвечает на `mcp_status`, пока сервер
   `harness` ещё `pending`, и старт падал с «the MCP server harness is pending»; теперь движок
   переспрашивает `mcp_status` каждые 200 мс до `connected` в пределах `startup-timeout`
   (`ClaudeCodeEngineTest` +1). Ручная приёмка на `claude` 2.1.353 (подписка, `haiku`): CLI
   на native — `providers add/list/test`, ход с `read_file` и `run_command`, `memory_save`,
   Ctrl+C посреди `run_command` и посреди текста (ход остановлен, REPL продолжает работу),
   `--resume` в новом процессе помнит маркер, `/context` показывает данные Claude Code;
   desktop — «Найти» нашёл `/opt/homebrew/bin/claude`, проверка подключения, карточки
   `read_file`/`run_command`, «Запомнено», остановка посреди `sleep 60` за 1,7 с, перезапуск
   приложения и продолжение сессии. Замечено, не исправлено (общее для всех провайдеров, не
   Claude Code): в восстановленной после перезапуска истории прерванный вызов инструмента
   отмечен ✓, а ответ прерванного хода показан как маркер ядра `[cancelled]`. Документация:
   README (раздел «Claude Code», шаблон, опции, переменные `HARNESS_CLAUDE_CODE_*`, тег
   тестов, модуль), `usage.md` (раздел с настоящим выводом CLI, неполадки), `run.md`
   (требования, `config.yml`, неполадки), `desktop.md` (форма, лента, e2e). PDF-руководства:
   демо-`claude` (`docs/manuals/src/demo-claude.mjs`, stream-json и `read_file` через
   MCP-сервер harness) в `bin/` фикстуры; глава CLI — `providers add` и агентный ход, глава
   desktop — скриншот формы Claude Code после «Найти». В форме desktop заголовок больше не
   повторяет вид, совпадающий с названием шаблона («Claude Code (Claude Code)»). Тестов Java
   1082 (+1), `clean check`, native smoke (14), e2e десктопа (13), live на JVM и native —
   зелёные.
