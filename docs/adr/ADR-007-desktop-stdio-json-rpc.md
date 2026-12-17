# ADR-007. Desktop-клиент и stdio JSON-RPC адаптер

- **Статус:** принято
- **Дата:** 2026-12-17
- **Контекст:** ADR-001, ADR-002, ADR-003, ADR-006, [desktop-plan.md](../desktop-plan.md),
  [desktop-app-prompt.md](../desktop-app-prompt.md)

## Контекст

Нужен графический клиент Harness Desktop на Electron: проекты и сессии в сайдбаре, чат со
стримингом ответа, thinking и вызовами инструментов, правая панель с изменёнными файлами,
контекстом и инструментами. Сейчас у harness один вход — REPL и подкоманды Picocli в терминале
(`in/cli`). Машинного API нет. Ограничения:

- бизнес-логика (сессии, сжатие, инструменты, провайдеры) остаётся в Java, GUI её не
  дублирует;
- harness собирается в native image (ADR-002): Spring AOT фиксирует набор бинов при сборке,
  `@ConditionalOnProperty` по режиму запуска не работает, Jackson видит только
  зарегистрированные для reflection типы;
- `TurnOutputPort` — синглтон, который `SendMessageService` и `AgentLoopService` получают в
  конструкторе; сейчас это `ConsoleTurnOutputAdapter`;
- JLine `Terminal` (бин `TerminalConfig`) привязан к stdout, `McpStartupReporter` печатает
  предупреждения MCP в терминал;
- ключ `ANTHROPIC_API_KEY` не должен попасть в GUI, в ошибки и в логи.

## Решения

### 1. Подкоманда `harness serve --stdio` с JSON-RPC 2.0 поверх NDJSON

`ServeCommand` подключается к `HarnessCommand` через `addSubcommand`, как `list` и `ps`
(ADR-003). Чтобы `in/cli` не зависел от `in/rpc`, `PicocliRunner` подключает все бины с
маркером `in/shared/HarnessSubcommand` в порядке их `@Order`. Процесс читает запросы из stdin и пишет ответы и уведомления в stdout: одно
JSON-RPC 2.0 сообщение на строку, UTF-8, `\n` в конце. Сетевой порт не открывается. Процессом
владеет Electron: запускает бинарник дочерним процессом, закрытие stdin означает конец работы.

Флаг `--stdio` обязателен и пока единственный транспорт: он оставляет место для других
транспортов без смены смысла подкоманды.

### 2. Входной адаптер `in/rpc` рядом с `in/cli`

Пакет `dev.localllm.harness.infrastructure.in.rpc` устроен по правилам проекта:

```text
in/rpc/
  ServeCommand, RpcServer (цикл чтения), RpcDispatcher (метод → обработчик)
  NdjsonTransport (stdin/stdout, сериализация записи)
  RpcTurnOutputAdapter (события хода → уведомления)
  dto/       records запросов, ответов и уведомлений
  mapper/    MapStruct: протокол ↔ Command / Query / Result
  handlers/  исключения → JSON-RPC error, класс на тему (сессии, модели, провайдеры, LLM, fallback)
```

`in.rpc` и `in.cli` друг от друга не зависят, это проверяет ArchUnit. Общее для обоих
адаптеров выносится в нейтральный пакет инфраструктуры (шаг 2 плана): состояние текущей сессии
из `ReplSession` (сессия, провайдер, модель, режим, thinking, `cwd`), `FileMentionExpander`,
распознавание diff из `ToolCallFormatter`. JLine-специфичное (`FileMentionCompleter`,
`SlashCommandCompleter`) остаётся в CLI.

Тексты ошибок RPC формируют свои обработчики в `in/rpc/handlers`: формулировки CLI ссылаются
на slash-команды (`/sessions`, `/provider`), которых в GUI нет.

### 3. Вывод хода переключается в runtime

Бин `TurnOutputPort` становится маршрутизатором с одним активным приёмником: по умолчанию
`ConsoleTurnOutputAdapter`, а `ServeCommand` при старте переключает его на
`RpcTurnOutputAdapter`. Это тот же приём, что с провайдерами в ADR-006: набор бинов
фиксирован при сборке native image, выбор делается в runtime. `ConsoleTurnOutputAdapter` не
меняется.

Предупреждения MCP идут тем же путём: `McpStartupReporter` пишет не в `Terminal`, а в приёмник
уведомлений, который в REPL печатает в терминал, а в `serve` отправляет `mcp.status` и `log`.

### 4. stdout принадлежит протоколу

В режиме `serve`:

- транспорт пишет в `FileOutputStream(FileDescriptor.out)`, а `System.out` переназначается на
  stderr до запуска чего-либо ещё, поэтому случайная печать не ломает поток;
- баннер выключен (`spring.main.banner-mode: off` уже по умолчанию), JLine `Terminal` в этом
  режиме не используется для вывода, ANSI-цветов нет;
- логи по-прежнему идут в `~/.harness/logs/harness.log`;
- запись в stdout сериализована: ответы и уведомления из разных потоков не перемешиваются
  внутри строки.

Чистоту stdout проверяет интеграционный тест: каждая строка — валидный JSON-RPC.

### 5. Модель исполнения

- Чтение stdin — один поток; каждый запрос выполняется в виртуальном потоке, ответ уходит,
  когда готов. Исключения — `initialize` и `shutdown`: они выполняются на потоке чтения, поэтому
  запрос, отправленный сразу после `initialize`, уже видит клиента инициализированным.
- Ход один на процесс. `turn.send` сразу отвечает `turnId` (UUIDv7), сам ход идёт
  уведомлениями `turn.*` и заканчивается `turn.complete` или `turn.error`. Второй `turn.send`
  и методы, меняющие сессию (`session.start`, `session.resume`, `session.compact`,
  `session.purge`, `provider.switch`, `model.switch`, `mode.set`, `thinking.toggle`), во
  время хода получают ошибку «ход уже выполняется». Чтение (`*.list`, `context.usage`,
  `session.history`) разрешено.
- Одно активное состояние сессии на процесс, как в REPL. `cwd` — параметр `session.start`,
  `session.resume` и `session.list`, а не рабочая директория процесса: одно окно GUI работает
  с разными проектами без перезапуска harness.
- Запросы идут параллельно, поэтому состояние сессии читается и меняется под одной блокировкой
  (`RpcConnection`). Метод, меняющий состояние, работает с копией и подменяет состояние только
  после успеха всех шагов: неудачный `session.start` или `model.switch` ничего не меняет. Порядок
  двух запросов, отправленных без ожидания ответа на первый, не гарантирован — GUI ждёт ответа.
- Закрытие stdin или `shutdown` отменяет ход (`CancelTurnUseCase`), закрывает MCP-клиенты и
  завершает процесс с кодом 0.

### 6. Версия протокола и ошибки

`initialize` — первый запрос. Клиент передаёт `protocolVersion`, harness отвечает своей. При
несовпадении мажорной версии — ошибка `-32003`, клиент показывает экран «обновите
приложение». Остальные методы до `initialize` получают `-32002`.

Ошибка — стандартный объект JSON-RPC `error`: `code` — шестизначный код `HarnessException`
числом (`300003` — сессия не найдена) или стандартный код JSON-RPC (`-32700`, `-32600`,
`-32601`, `-32602`, `-32603`); `message` — понятный текст на русском; `data.harnessCode` —
исходный код строкой. Новое исключение `TurnInProgressException` получает код `200002`. Ключ
API в `message`, `data` и логи не попадает.

### 7. Electron владеет процессом, renderer его не видит

- main: `HarnessProcess` запускает бинарник (`HARNESS_BIN` в dev, `extraResources/bin/harness`
  в дистрибутиве), разбирает NDJSON, сопоставляет `id` с Promise, рассылает уведомления,
  перезапускает процесс при падении. Окружение берётся из login-shell (`zsh -ilc env`): на
  macOS GUI-приложение не видит `.zshrc`, а ключ API задаётся там.
- preload: `contextBridge.exposeInMainWorld('harness', api)` — по типизированной функции на
  метод протокола и `on(event, cb)` для уведомлений; сырой `ipcRenderer` наружу не отдаётся.
- renderer: `contextIsolation: true`, `sandbox: true`, `nodeIntegration: false`, строгий CSP.
- Типы протокола описаны один раз в `harness-desktop/src/shared/protocol.ts`.

## Рассмотренные альтернативы

| Вариант | Почему нет |
|---|---|
| Локальный HTTP + SSE | Открытый порт на localhost: любой локальный процесс или страница в браузере может вызвать агента, который выполняет команды без подтверждения; нужны токен, выбор свободного порта, CORS. Процесс всё равно запускает Electron, так что сеть ничего не даёт |
| WebSocket | Те же проблемы порта и аутентификации; двунаправленность уже есть у stdio |
| REPL под pty с разбором ANSI | Вывод рассчитан на человека и меняется вместе с UX терминала; стриминг, карточки инструментов и ошибки пришлось бы восстанавливать регулярками; нет ответов на запросы |
| gRPC по stdio или сокету | Тяжёлая зависимость для native image и для Electron ради десятка методов; схема protobuf дублирует records |
| JNI / встраивание JVM в Electron | Ломает модель «один native-бинарник», сложная сборка под каждую платформу |

## Последствия

- Новый входной адаптер не меняет ядро, кроме двух добавлений в `harness-application`:
  query истории сессии для `session.history` (роли, текст, вызовы инструментов; без thinking и
  непрозрачного состояния провайдера) и `TurnInProgressException`. Оба — с unit-тестами на
  фейках.
- `TurnOutputPort` и вывод MCP-предупреждений переходят на переключаемый приёмник; поведение
  REPL прежнее, существующие тесты не меняют ожиданий.
- Native image: DTO протокола (`in/rpc/dto`) регистрируются для Jackson через
  `RuntimeHintsRegistrar` / `@RegisterReflectionForBinding`; native-тест
  (`-PincludeTags=native`) прогоняет `initialize` → `turn.send` против WireMock. MapStruct
  генерирует код при компиляции и reflection не требует.
- `edit_file` уже возвращает `Edited <path>` и unified diff (`TextDiff`): `turn.toolResult`
  передаёт diff отдельным полем, GUI считать diff не нужно.
- Протокол становится публичным контрактом между двумя частями репозитория: изменения
  несовместимые по форме требуют новой мажорной `protocolVersion`, совместимые — только
  добавляют поля.
- Electron-приложение живёт в `harness-desktop/` вне Gradle и собирается своим инструментом;
  бинарник `harness` кладётся в его ресурсы при сборке дистрибутива.
- Схема протокола — в [desktop-plan.md](../desktop-plan.md#протокол).
