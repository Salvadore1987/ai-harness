# План: десктоп-приложение Harness Desktop (Electron + stdio JSON-RPC)

Постановка задачи — [desktop-app-prompt.md](desktop-app-prompt.md). Архитектура —
[ADR-001](adr/ADR-001-architecture.md), native image — [ADR-002](adr/ADR-002-native-image.md),
подкоманды Picocli — [ADR-003](adr/ADR-003-model-listing-commands.md), провайдеры —
[ADR-006](adr/ADR-006-runtime-llm-providers.md). Общие правила и Definition of Done — как в
[implementation-plan.md](implementation-plan.md).

Шаги выполняются строго по одному. После каждого шага: `./gradlew build` (и для шагов Electron
`npm run lint && npm run typecheck && npm test`) зелёные, коммит в формате Conventional Commits,
push, затем остановка до подтверждения. Выполненные пункты отмечаются ✅ вместо `[ ]`.

## Цель

Графический клиент к существующему агенту Harness: сайдбар с проектами и сессиями, чат со
стримингом, thinking и карточками инструментов, правая панель с результатами, контекстом и
инструментами. Harness запускается дочерним процессом и общается с GUI по stdio JSON-RPC 2.0
(NDJSON). Бизнес-логика остаётся в Java.

## Решения

| Вопрос | Решение | Почему |
|---|---|---|
| Транспорт GUI ↔ harness | `harness serve --stdio`: JSON-RPC 2.0, одно сообщение на строку | Нет сетевого порта: нет вопросов с безопасностью localhost и конфликтом портов; процессом владеет Electron |
| Отвергнутые варианты | Локальный HTTP+SSE, WebSocket, REPL под pty с разбором ANSI | Порт и аутентификация; хрупкий разбор вывода, рассчитанного на человека |
| Место адаптера | `harness-infrastructure/.../in/rpc` (`dto/`, `mapper/`, `handlers/`) | Входной адаптер рядом с `in/cli`, по ADR-001 |
| Вывод хода | `RpcTurnOutputAdapter implements TurnOutputPort`, выбор адаптера по режиму запуска | `ConsoleTurnOutputAdapter` и CLI не меняются |
| Общее состояние сессии | Выносится из `ReplSession` в нейтральный пакет; `FileMentionExpander` — туда же | `in.rpc` и `in.cli` не зависят друг от друга (ArchUnit) |
| Клиент | `harness-desktop/` вне Gradle: Electron + electron-vite, React 19, TS strict, Tailwind, Zustand | Стек из постановки |
| Безопасность renderer | `contextIsolation`, `sandbox`, без `nodeIntegration`, строгий CSP, API только через `contextBridge` | Ключ API и процесс недоступны из renderer |
| Макет | [Шаблон UI](https://claude.ai/artifact/PuK41oMDxaDfGg3MT6kaPX): главный экран, состояния и окна | Согласованная компоновка до кода |

## Вне рамок

HTTP-сервер и сетевые порты в harness, разбор ANSI-вывода REPL, дублирование логики сессий,
сжатия и инструментов в TypeScript, светлая тема, плитки Docs / Sheets / Slides / Browser,
лайки и озвучка ответов, бренд и тексты Claude.

## Задачи

0. ✅ **Шаблон UI.** Интерактивный макет: три колонки, сайдбар, чат с thinking, карточками
   инструментов и diff, композер с селекторами, правая панель; отдельно — палитра ⌘K, меню
   `/` и `@`, пустая сессия, настройки, подтверждение смены провайдера, экран ошибки.

1. ✅ **План и ADR-007.**
   - ✅ `docs/desktop-plan.md` — этот план.
   - ✅ `docs/adr/ADR-007-desktop-stdio-json-rpc.md`: контекст, варианты (stdio JSON-RPC,
     HTTP+SSE, WebSocket, pty + ANSI), решение, последствия для native image (AOT,
     reflection-конфиг Jackson для DTO протокола).
   - ✅ Схема протокола в этом файле (раздел «Протокол» ниже): методы, параметры, ответы,
     уведомления, коды ошибок.

2. ✅ **Java: нейтральное состояние сессии.**
   - ✅ Вынести состояние сессии из `ReplSession` (провайдер, модель, режим, thinking,
     текущая сессия, `cwd`) в пакет, общий для `in/cli` и будущего `in/rpc`.
   - ✅ Вынести `FileMentionExpander` и распознавание diff из `ToolCallFormatter` из
     `in/cli` / `out/console`; `FileMentionCompleter` и `SlashCommandCompleter` (JLine)
     остаются в CLI.
   - ✅ ArchUnit: `in.rpc` ↛ `in.cli`, `in.cli` ↛ `in.rpc`.
   - ✅ Поведение CLI не меняется: существующие тесты зелёные без правок ожиданий.

   *Итог:* новый пакет `infrastructure/in/shared`: `SessionState` (бывший `ReplSession`),
   `SessionMode` (бывший `ReplMode`) и `FileMentionExpander`. Флаг `--verbose` ушёл из
   состояния сессии: `TurnExecutor` берёт его из `DisplayOptions`, где он уже был для
   `ConsoleTurnOutputAdapter`. Конвертер `--mode` переименован в `SessionModeConverter` и
   остался в CLI. Распознавание diff `edit_file` — `out/tools/EditDiff`, им пользуются
   `ToolCallFormatter` и `ConsoleTurnOutputAdapter`. ArchUnit: `in.cli` ↛ `in.rpc`,
   `in.rpc` ↛ `in.cli` (пока пакета нет, правило допускает пустой набор), `in.shared` ↛
   `in.cli`, `in.rpc`, JLine и Picocli. Новые тесты: `SessionStateTest` (4), `EditDiffTest`
   (3); в существующих тестах поменялись только конструкторы. Тестов 428 (+7),
   `./gradlew build` зелёный.

3. ✅ **Java: каркас `in/rpc`.**
   - ✅ `ServeCommand` (`serve --stdio`), подключён к `HarnessCommand` через
     `addSubcommand`.
   - ✅ NDJSON-транспорт: чтение stdin построчно, запись в stdout под блокировкой,
     сопоставление `id`.
   - ✅ Диспетчер методов; `initialize` (версии протокола и harness, провайдеры, активные
     провайдер / модель / режим / thinking, `cwd`) и `shutdown`.
   - ✅ `handlers/`: `HarnessException` → JSON-RPC `error` с кодом и текстом на русском,
     по классу на тему; ключ API в ошибки и логи не попадает.
   - ✅ Чистый stdout: транспорт пишет в `FileDescriptor.out`, `System.out` → stderr, без
     баннера, JLine и ANSI; тест, что в stdout только валидный NDJSON.
   - ✅ `-32002` до `initialize`, `-32003` при несовместимой версии протокола.
   - ✅ Закрытие stdin завершает процесс.

   *Итог и отличия от плана:* пакет `in/rpc`: `ServeCommand`, `RpcServer` (цикл чтения),
   `RpcDispatcher` (проверка запроса и маршрутизация по бинам `RpcMethod`), `NdjsonWriter`,
   `RpcConnection` (флаг инициализации и `SessionState` клиента), `RpcParams`; методы
   `method/InitializeMethod` и `method/ShutdownMethod`; DTO в `dto/`, MapStruct `RpcMapper` и
   `RpcEnvelopeMapper` в `mapper/`, восемь обработчиков и `RpcErrorReporter` в `handlers/`
   (тексты как в CLI, но без ссылок на slash-команды; имена с префиксом `Rpc`, чтобы бины не
   конфликтовали с CLI). Подкоманды теперь подключаются через маркер
   `in/shared/HarnessSubcommand`: `PicocliRunner` не знает об `in/rpc`, ArchUnit `in.cli` ↛
   `in.rpc` действует уже на реальных классах. Версия harness вынесена в
   `config/HarnessVersion`. `rpcJsonMapper` объявлен с `defaultCandidate = false`: второй
   бин `JsonMapper` ломал автоконфигурацию HTTP-конвертеров. `initialize` и `shutdown`
   выполняются на потоке чтения, остальные запросы — в виртуальных потоках: иначе запрос сразу
   после `initialize` мог его обогнать и получить `-32002` (ADR-007 обновлён). Неизвестный
   метод до `initialize` тоже получает `-32002`. Первый `initialize` выбирает провайдера
   `harness.provider` и его модель по умолчанию и не падает, если провайдер недоступен. DTO
   протокола зарегистрированы в `NativeHintsConfig` (native-тест — шаг 5). Тесты:
   `RpcServerTest` (9, сервер на потоках в памяти), `RpcErrorReporterTest` (13),
   `RpcMapperTest` (2), `ServeStdioIT` — `harness serve --stdio` отдельным JVM-процессом на
   пайпах: в stdout три валидные строки JSON-RPC, код выхода 0. Тестов 453 (+25),
   `./gradlew build` зелёный.

4. ✅ **Java: запросы без стриминга.**
   - ✅ `session.start`, `session.resume`, `session.list`, `session.purge`,
     `session.compact`.
   - ✅ `session.history`: новый query в `harness-application`, если подходящего порта нет
     (роли, текст, вызовы инструментов), с unit-тестами на фейках.
   - ✅ `provider.list` / `provider.switch`, `model.list` / `model.switch`, `model.running`, `model.stop`.
   - ✅ `thinking.toggle`, `mode.set`, `tools.list`, `context.usage`, `answer.save`.
   - ✅ MapStruct-мапперы протокол ↔ Command/Query/Result; unit-тесты мапперов и диспетчера.

   *Итог и отличия от плана:* 17 методов в `in/rpc/method`, по классу на метод; params и
   results — records в `dto/`, преобразования — `RpcMapper` (обёртки списков вида
   `{sessions: [...]}` и `ListSessionsCriteria` написаны default-методами: MapStruct не строит
   bean из единственного параметра-`Iterable`, а `Path` им является). В application — новый
   `GetSessionHistoryQuery` (`SessionHistoryCriteria` → `HistoryMessageResult` с
   `ToolCallResult`): сообщения без `system` (сводка сжатия тоже скрыта), неизвестная сессия —
   `SessionNotFoundException`. `RpcConnection` теперь хранит состояние под `ReentrantLock`
   (`withState`, `withSession`, `replaceState`); меняющие методы работают с копией
   (`SessionState.copyIn` / `copy`) и подменяют состояние только после успеха (ADR-007
   дополнен). Выбор модели и режима как в REPL — `RpcSessionSettings`: модель без thinking
   выключает его, без инструментов возвращает режим chat. Уточнения протокола (раздел ниже
   обновлён): методы списков (`provider.list`, `model.list`, `model.running`, `model.stop`,
   `tools.list`) работают и без сессии; 300003 до `session.start` получают только методы,
   которым нужна текущая сессия, — новое `NoActiveSessionException` с кодом
   `SessionNotFoundException`, текст «Сессия не начата…»; `cwd` — абсолютный путь к
   существующей директории, иначе `-32602`; `provider.switch` на активного провайдера ничего не
   меняет; `mode.set agent` и `session.start` с `mode: agent` на модели без инструментов —
   `-32602`; `model.running` у Anthropic — пустой список, `model.stop` — `300005`. DTO
   протокола добавлены в `NativeHintsConfig`. Тесты: `GetSessionHistoryQueryServiceTest` (3),
   `RpcSessionMethodsTest` (15) и `RpcModelMethodsTest` (18) — диспетчер с реальными
   сервисами на фейках портов, `RpcMapperTest` (+8), `SessionStateTest` (+2). Тестов 499 (+46),
   `./gradlew build` зелёный.

5. ✅ **Java: ход и стриминг.**
   - ✅ `turn.send` (chat → `SendMessageUseCase`, agent → `RunAgentTurnUseCase`) сразу
     возвращает `turnId`; `@путь` разворачивается `FileMentionExpander`.
   - ✅ `turn.cancel`; `TurnInProgressException` (`200002`) для второго `turn.send` и
     методов, меняющих сессию, во время хода.
   - ✅ `TurnOutputPort` — переключаемый маршрутизатор: `ConsoleTurnOutputAdapter` по
     умолчанию, `RpcTurnOutputAdapter` в `serve`; REPL не меняется.
   - ✅ `RpcTurnOutputAdapter`: `turn.thinking`, `turn.content`, `turn.toolCall`,
     `turn.toolResult` (unified diff для `edit_file`), `turn.complete`, `turn.error`,
     `session.compacted`.
   - ✅ `McpStartupReporter` пишет в переключаемый приёмник: терминал в REPL, уведомления
     `mcp.status` и `log` в `serve`.
   - ✅ Закрытие stdin отменяет ход и завершает MCP-клиенты.
   - ✅ Интеграционный тест: `serve` на пайпах, NDJSON-скрипт, сверка потока уведомлений,
     LLM через WireMock.
   - ✅ Reflection hints для DTO протокола; native-тест (`-PincludeTags=native`):
     `initialize` → `turn.send`.

   *Итог и отличия от плана:* `RpcTurns` готовит ход в `turn.send` (под блокировкой
   `RpcConnection`, на копии состояния) и запускает его в виртуальном потоке только после того,
   как ответ `{turnId}` записан: для этого у `RpcMethod` появился хук `afterResponse`, его
   вызывает `RpcServer`. Так ни одно уведомление `turn.*` не обгоняет ответ. Методы, меняющие
   сессию (`session.start`, `session.resume`, `session.purge`, `session.compact`,
   `provider.switch`, `model.switch`, `mode.set`, `thinking.toggle`), во время хода получают
   `200002` (`RpcConnection.withIdleState` / `withIdleSession`); чтение разрешено.
   **Уточнение протокола:** `turn.complete` (или `turn.error`) — последнее уведомление хода, оно
   уходит уже после того, как ход освободил сессию, поэтому `session.compacted` приходит *до*
   `turn.complete`. Первая версия отправляла `turn.complete` прямо из `onComplete`, и
   интеграционный тест поймал гонку: `mode.set` сразу после `turn.complete` получал `200002`,
   потому что после ответа ещё шло автосжатие. Маршрутизатор —
   `out/routing/RoutingTurnOutputAdapter` (`@Primary`), `ServeCommand` переключает его на
   `RpcTurnOutputAdapter`. MCP: `McpStartupReporter` хранит последнее состояние каждого сервера
   (новое состояние `connecting` шлёт `McpConnector`) и принимает `McpStatusListener`;
   `InitializeMethod` подключает `RpcMcpStatusListener` после своего ответа — клиент получает
   накопленные `mcp.status` и `log`, а затем изменения; терминал после этого не печатает ничего.
   Подключение MCP начинается при старте приложения, ещё до `initialize`, поэтому слушатель
   получает и то, что случилось раньше. `shutdown` и конец stdin отменяют ход и ждут его до 10 с;
   MCP-клиенты закрывает Spring при выходе. Уведомление, которое нельзя записать (клиент ушёл),
   отбрасывается без ошибки хода (`RpcNotifier`). `edit_file`: `EditDiff.headline` / `diff`
   делят вывод на `Edited <path>` и diff. Новые классы: `RpcTurns`, `RpcTurnOutputAdapter`,
   `RpcNotifier`, `RpcMcpStatusListener`, `method/TurnSendMethod`, `method/TurnCancelMethod`,
   MapStruct `RpcNotificationMapper`, 12 DTO (зарегистрированы в `NativeHintsConfig`);
   в application — `TurnInProgressException`; в infrastructure добавлен
   `java-uuid-generator` для UUIDv7 `turnId`. Тесты: `RpcTurnMethodsTest` (7: стриминг chat,
   `@`-упоминания, agent с инструментом, `turn.error`, отказ изменений и отмена во время хода,
   `shutdown` во время хода, ошибки параметров), `RpcTurnOutputAdapterTest` (2),
   `RpcNotificationMapperTest` (6), `McpStartupReporterTest` (3),
   `RoutingTurnOutputAdapterTest` (2), `EditDiffTest` (+2), `RpcServerTest` (+1: повтор MCP после
   `initialize`), `ServeTurnIT` — отдельный JVM-процесс на пайпах, Ollama в WireMock: ход chat,
   ход agent с `read_file`, `shutdown`, код выхода 0; `NativeImageSmokeIT` (+1:
   `initialize` → `session.start` → `turn.send` в native-бинарнике). Тестов 523 (+24),
   `./gradlew build` зелёный.

6. ✅ **Electron: каркас `harness-desktop`.**
   - ✅ electron-vite, React 19, TypeScript strict, Tailwind, Zustand, ESLint + Prettier,
     Vitest.
   - ✅ `src/shared/protocol.ts`: типы протокола, общие для main, preload и renderer.
   - ✅ `HarnessProcess` (main): spawn `HARNESS_BIN` (по умолчанию `../bin/harness`), разбор
     NDJSON, `id` ↔ Promise, рассылка уведомлений, перезапуск при падении, `shutdown` при
     выходе.
   - ✅ Окружение login-shell (`zsh -ilc env`) один раз при старте.
   - ✅ Preload: `contextBridge.exposeInMainWorld('harness', api)`, типизированные методы и
     `on(event, cb)`; сырой `ipcRenderer` наружу не отдаётся.
   - ✅ Окно: `contextIsolation`, `sandbox`, без `nodeIntegration`, CSP,
     `setWindowOpenHandler` → системный браузер.
   - ✅ Vitest: разбор NDJSON и сопоставление ответов.

   *Итог и отличия от плана:* Electron 45, electron-vite 6 (Vite 8), React 19.3, Tailwind 4,
   Zustand 5, ESLint 10 (`strictTypeChecked`), Vitest 5; версии закреплены точно (`.npmrc`
   `save-exact`). TypeScript — 6.0, а не 7: typescript-eslint пока поддерживает только
   `<6.1`. `package.json` без `"type": "module"`: main и preload собираются в CommonJS, иначе
   preload не загрузится в `sandbox`. main разделён на чистые части: `NdjsonDecoder`
   (склейка UTF-8 через границы чанков, `\r\n`, пустые строки) и `RpcClient` (нумерация,
   сопоставление `id`, уведомления, `rejectAll` при выходе процесса) — и `HarnessProcess`,
   который владеет процессом: `initialize` отправляет сам main, `initialize` и `shutdown`
   renderer недоступны (белый список `CLIENT_METHODS`). Статус процесса —
   `HarnessStatus`: `starting`, `ready` (с результатом `initialize`), `restarting`, `failed`
   (причина и последние 16 КБ stderr), `stopped`. Перезапуск — не больше 3 падений за 60 с,
   затем `failed`; ошибка `initialize` (например, `-32003`) и отсутствие бинарника — сразу
   `failed` без перезапуска. Остановка: `shutdown`, затем закрытие stdin, `SIGTERM`,
   `SIGKILL` с тайм-аутом 5 с на шаг; `before-quit` ждёт её. Окружение login-shell:
   `$SHELL -ilc` запускает сам Electron как Node (`ELECTRON_RUN_AS_NODE`) и печатает
   `process.env` JSON-ом между маркерами — вывод rc-файлов не мешает, многострочные значения
   не ломаются; при ошибке или тайм-ауте — окружение процесса. **Уточнение API:** ошибка
   запроса в renderer — простой объект `HarnessFailure {code, message, harnessCode}`, а не
   `Error`: `contextBridge` сохраняет у `Error` только `message`. Preload отдаёт по функции на
   метод (`harness.session.start(...)`), `on`, `status`, `onStatus`, `restart`; IPC-обработчики
   main принимают вызовы только от главного фрейма своего окна. CSP: строгий meta-тег
   вставляется при сборке (`file://` без заголовков), в dev main ставит заголовок с
   `'unsafe-inline'` и `ws:` для HMR; разрешения сессии запрещены, навигация вне приложения
   уходит в системный браузер. Renderer пока — экран состояния подключения (версии,
   провайдеры, stderr и «Перезапустить»). Тестов 26: `NdjsonDecoder` (5), `RpcClient` (7),
   `login-env` (4), `HarnessProcess` (10) против фейкового `serve --stdio` на Node — готовность,
   ответы и ошибки, `shutdown`, убийство зависшего процесса, перезапуск после падения и
   отказ после лимита, падение готового процесса с ожидающим запросом, `-32003`, нет
   бинарника, `restart()`. Вручную: с настоящим native-бинарником `initialize` →
   `provider.list` → `shutdown`; собранное приложение поднимает harness и гасит его при выходе.

7. ✅ **Electron: layout и сайдбар.**
   - ✅ Три колонки, ширина боковых меняется перетаскиванием и запоминается.
   - ✅ Проекты: добавление через диалог выбора папки, хранение в `userData`, активный
     проект задаёт `cwd`.
   - ✅ Новая сессия (`⌘N`), «Недавние» из `session.list`, «Закреплённые» (хранит клиент),
     меню `…`: закрепить, переименовать локально, удалить.
   - ✅ Поиск и палитра команд (`⌘K`).
   - ✅ Индикатор провайдера и его доступности, кнопка настроек.

   *Итог и отличия от плана:* **Протокол:** добавлен `session.delete {sessionId} →
   {sessionId}` — в протоколе было только `session.purge`, а «Удалить» в меню должно удалять
   сессию с диска. В application — `DeleteSessionCommand`, `DeleteSessionUseCase`,
   `DeleteSessionService` (через существующий `SessionCatalogPort.delete`) и
   `ActiveSessionDeletionException` с новым кодом `300006`; в `in/rpc` — `SessionDeleteMethod`
   (под `withIdleState`, как `session.purge`), DTO в `NativeHintsConfig`, текст ошибки в
   `RpcSessionErrorHandler`. Тесты: `SessionServicesTest` (+3), `RpcSessionMethodsTest` (+4);
   Java-тестов 530 (+7). Клиент удаляет текущую сессию так: сначала `session.start`, потом
   `session.delete`. **Клиент:** настройки (`Prefs`: проекты, активный проект, закрепления,
   локальные названия, ширины колонок) хранит main в `userData/harness-desktop.json`
   (`PrefsFile`: запись через временный файл и очередь, чтение через `normalizePrefs`, которая
   отбрасывает битые записи и зажимает ширины). Preload получил `prefs.load/save` и
   `dialog.pickDirectory`. Состояние renderer — `createWorkspaceStore(api)` на
   `zustand/vanilla`: API передаётся параметром, поэтому стор тестируется на фейке. Смены
   сессии идут последовательно (очередь), ошибки harness показываются плашкой в центре. Выбор
   проекта сразу делает `session.start`: сессия попадает в каталог только с первым сообщением,
   так что пустых записей в «Недавних» не появляется. После перезапуска harness открытая сессия
   продолжается через `session.resume`, если её уже сохранили, иначе начинается новая.
   «Закреплённые» показываются для активного проекта; закрепление удалённой сессии снимается
   при обновлении списка. Переименование — поле прямо в строке (Enter/Esc/blur). Удаление
   сессии и `/purge` — через диалог подтверждения. Палитра `⌘K`: команды (новая сессия,
   добавить проект, `/purge`, перезапуск harness), другие проекты, сессии проекта; поиск по
   всем словам без учёта регистра и `ё`, стрелки, Enter, Esc. Горячие клавиши сопоставляются по
   `event.code`, поэтому работают и в русской раскладке. Разделители колонок — `role="separator"`,
   двигаются и мышью, и стрелками; ширина сохраняется по окончании перетаскивания. Список
   сессий обновляется, когда окно получает фокус (сессии могли появиться из CLI). В проекте
   есть пункт «Убрать из списка» (папка и сессии на диске остаются). Кнопка настроек пока
   неактивна — окно настроек в шаге 10; правая панель — заглушка до шага 10. Добавлен
   `lucide-react`. Тестов Vitest 57 (+31): `prefs` (6), `PrefsFile` (3), `sessions` (3),
   `palette` (3), `time` (3), стор (13). Вручную: собранное приложение с native-бинарником
   показывает проекты и реальные сессии, палитру и меню сессии.

8. ✅ **Electron: чат.**
   - ✅ Стриминг ответа, markdown (`react-markdown` + `remark-gfm`), блоки кода с Shiki,
     языком и кнопкой копирования.
   - ✅ Блок «Размышления»: развёрнут во время стрима, свёрнут после хода.
   - ✅ Карточки инструментов со статусом; вывод и цветной diff по раскрытию.
   - ✅ Строка действий: копировать, повторить, сохранить (`answer.save`), время.
   - ✅ Автопрокрутка с остановкой при ручной прокрутке и кнопкой «вниз».
   - ✅ Плашка `session.compacted`; отмена хода.

   *Итог и отличия от плана:* Добавлены react-markdown 10.1, remark-gfm 4.0, Shiki 4.6. Модель
   ленты — чистые функции `lib/chat.ts`: записи `user`, `assistant` (блоки thinking, text и
   tool в порядке прихода, фаза `streaming`/`completed`/`cancelled`/`interrupted`/`failed`) и
   `compaction`; `historyToEntries` собирает ход из сохранённой истории (`edit_file` из
   истории разбирается на `Edited <путь>` и diff). Стор `createChatStore(api, workspace)`:
   уведомления, которые обогнали ответ `turn.send`, «называют» ход первыми; уведомления чужого
   хода игнорируются; отмена до получения `turnId` откладывается до него; инструменты без
   результата к концу хода помечаются ошибкой; при смене сессии лента сбрасывается и
   загружается `session.history` (`300003` для ещё не сохранённой сессии — пустая лента); при
   потере соединения идущий ход помечается ошибкой; после хода обновляются «Недавние».
   Shiki — `shiki/core` с JavaScript regex engine (без WebAssembly: CSP `script-src 'self'`
   его не пропустит), модуль и грамматики грузятся лениво; код подсвечивается после окончания
   хода, во время стрима — простой текст. Markdown без сырого HTML, ссылки уходят в системный
   браузер. «Сохранить» есть только у последнего ответа (`answer.save` берёт последний) и
   открывает системный диалог сохранения; «Повторить» отправляет запрос ещё раз; время —
   относительное и длительность хода (у истории времени нет). **API preload:**
   `dialog.saveFile` и `clipboard.writeText` (буфер обмена через main: у renderer нет
   разрешений). **Композер:** чтобы чат был рабочим, добавлено минимальное поле — `Enter`
   отправляет, `Shift+Enter` переносит строку, во время хода кнопка «Стоп»; `Esc`, `@`, `/`,
   селекторы — в шаге 9. Тестов Vitest 88 (+31): `lib/chat` (11), `lib/tools` (7),
   стор чата (13). Вручную с native-бинарником и Ollama: чат с thinking, кодом и таблицей;
   agent-ход с `read_file` и `edit_file` (diff), отмена хода, автопрокрутка, восстановление
   истории при возврате к сессии.

9. ✅ **Electron: композер.**
   - ✅ `Enter` — отправить, `Shift+Enter` — перенос; «Стоп» и `Esc` во время хода.
   - ✅ `+` и автодополнение `@` для файлов проекта.
   - ✅ Меню `/` — аналог slash-команд REPL.
   - ✅ Селекторы провайдера (смена — с подтверждением и новой сессией), модели, режима,
     thinking; кольцо `context.usage`.
   - ✅ Предупреждение режима agent с путём `cwd`.

   *Итог и отличия от плана:* Протокол и Java не менялись. **Файлы для `@` и `+`** читает
   main, а не harness: в preload добавлены `files.list({root, path})` (дети одной папки, папки
   первыми, не больше 500) и `dialog.pickFiles(root)` (системный диалог, пути относительно
   проекта; файлы вне проекта и с пробелом или `@` в пути пропускаются — `FileMentionExpander`
   их не разберёт). Main отвечает только для `root` из списка проектов в настройках и
   проверяет через `realpath`, что папка внутри проекта (симлинк наружу — пустой список).
   Автодополнение — как в REPL (`FileMentionCompleter`): по папкам, скрытые — только при
   префиксе с `.`; папка оставляет меню открытым, файл завершается пробелом; список папки
   запрашивается заново для каждого нового `@`, чтобы были видны файлы, только что записанные
   агентом. **Меню `/`:** команды REPL без `/exit` в том же порядке (`lib/slash.ts`);
   стрелки, Enter/Tab, Esc закрывает меню, не останавливая ход; полностью набранная команда
   по Enter выполняется, команда без аргументов выполняется сразу при выборе. Исполнитель
   `createCommandRunner(api, workspace, chat)`: `/clear` — новая сессия, `/sessions` —
   палитра `⌘K`, `/purge` — с подтверждением, `/resume [id]` — по уникальному префиксу id
   (без id — последняя другая сессия), `/save [файл]` — по пути относительно проекта или
   через диалог, `/provider`, `/model`, `/think`, `/mode` — через стор; вывод `/help`,
   `/context`, `/list`, `/ps`, `/stop`, `/tools` и ошибки команд — служебные записи ленты
   (`kind: 'info'`, не сохраняются в истории), `/compact` — та же плашка, что у автосжатия.
   **Тулбар:** `+`, режим (agent недоступен у модели без инструментов), thinking (недоступен у
   модели без него), провайдер (недоступные — неактивны; смена — диалог подтверждения, затем
   `provider.switch` и новая сессия), модель (список `model.list` при открытии), кольцо
   контекста (серое, с 70% — янтарное, с 90% — красное). Настройки блокируются во время хода
   и смены сессии. `context.usage` запрашивается при открытии сессии, после хода, смены
   модели, режима, thinking и `/compact`. Над полем в режиме agent — плашка с путём `cwd`.
   `Esc` во время хода — глобальная клавиша, если его не забрали диалог, палитра или меню.
   **Длинные имена моделей** (`hf.co/автор/…-GGUF:IQ2_M`) показываются сокращёнными
   (`lib/models.ts`): без реестра и автора, а длиннее 32 символов — с `…` в середине, тег
   сохраняется; полное имя — во всплывающей подсказке, в запросах уходит только оно. Так —
   в тулбаре, списке моделей, сайдбаре, пустом состоянии чата, `/list` и `/ps`. `/model`
   принимает и сокращённое имя: точное совпадение, иначе единственная модель, чьё полное или
   короткое имя начинается с аргумента. Списки провайдера и модели выровнены по правому
   краю кнопки, чтобы не заходить на правую панель.
   Тестов Vitest 126 (+38): `mention` (6), `slash` (4), `models` (5), `project-files` (4),
   исполнитель команд (12), стор workspace (+5), стор чата (+2). Вручную с native-бинарником и Ollama:
   меню `/` и `@`, `/mode`, `/think`, `/tools`, `/context`, `/list`, ход с `@README.md`,
   отмена по `Esc`, кольцо после хода, подтверждение смены провайдера и ошибка недоступного
   anthropic без смены сессии.

10. ✅ **Electron: правая панель, настройки, ошибки.**
    - ✅ «Результаты»: файлы из `write_file`, `edit_file`, `save_answer`; превью (код,
      markdown, diff) и «Открыть в Finder».
    - ✅ «Контекст» с кнопкой «Сжать»; «Инструменты» и статусы MCP.
    - ✅ Пустое состояние панели; скрытие `⌘B`.
    - ✅ Окно настроек (`⌘,`): путь к бинарнику, стартовый провайдер, показ thinking, тема;
      подсказка про `ANTHROPIC_API_KEY`.
    - ✅ Экран ошибки: stderr процесса и «Перезапустить».

    *Итог и отличия от плана:* Протокол и Java не менялись. **«Результаты»** собираются в
    renderer из карточек инструментов ленты (`lib/outputs.ts`), в том числе восстановленных из
    истории: успешные `write_file` (по `Created`/`Overwrote … (N lines)`), `edit_file` (diff,
    `+N −M` суммируются с последней полной записи) и `save_answer` (путь из
    `Saved … to <файл>`); пути внутри проекта показываются относительными, свежие — сверху.
    Превью читает main: в preload добавлены `files.read({root, path})` (не больше 512 КБ,
    UTF-8; NUL в первых 8 КБ — двоичный файл без превью) и `files.reveal` (Finder через
    `shell.showItemInFolder`); оба работают только для проекта из настроек и через `realpath`
    отказывают файлам вне него. Markdown рендерится, код подсвечивается Shiki до 64 КБ, для
    `edit_file` есть вкладка «Изменения» с diff; открытый файл перечитывается, когда агент
    меняет его снова. Карточки `write_file`/`edit_file`/`save_answer` в ленте получили кнопку
    «Открыть в панели». **MCP:** первые `mcp.status` приходят сразу после `initialize`, когда
    renderer может ещё не слушать, поэтому main хранит последние состояния серверов (сброс при
    каждом новом процессе) и отдаёт их через `mcpServers()`; дальше — уведомления. Подключение
    сервера перезапрашивает `tools.list`. «Сжать историю» выполняет тот же `/compact`, кнопка
    неактивна во время хода. **Скрытие панели:** `⌘B`, кнопки в шапках панели и чата, пункт
    палитры; без проекта панель показывает пустое состояние. **Настройки** (`⌘,`, шестерёнка
    сайдбара, палитра) хранятся в `prefs.settings`: путь к бинарнику (абсолютный; порядок —
    настройки, `HARNESS_BIN`, встроенный, `../bin/harness` в dev; показывается текущий путь,
    его источник и «Файл не найден»; смена сразу перезапускает harness), провайдер при запуске
    (`session.start` с этим провайдером для первой сессии после запуска приложения, если он
    доступен — у `serve` нет `--provider`), показ thinking (скрывает блоки размышлений в
    ленте), тема — только тёмная. **Экран ошибки** уже показывал stderr и «Перезапустить»;
    добавлены копирование stderr, кнопка «Настройки» и подсказка про путь к бинарнику, если
    процесс не запустился. Тестов Vitest 155 (+29): `outputs` (7), стор панели (6),
    `readProjectFile` (4), `resolveBinary` (3), `normalizeSettings` (3), `applyMcpStatus` (1),
    `setCommand` у `HarnessProcess` (1), стор workspace (+4). Ручная проверка интерфейса с
    native-бинарником в этом шаге не проводилась.

11. ✅ **Дистрибутив, e2e, документация.**
    - ✅ electron-builder: macOS dmg (Linux AppImage по возможности), `bin/harness` в
      `extraResources`.
    - ✅ Playwright (`_electron`) e2e против harness с фейковым провайдером.
    - ✅ `docs/desktop.md`, раздел в `README.md`.

    *Итог и отличия от плана:* Протокол и Java не менялись. **Дистрибутив:**
    `electron-builder.yml`, `npm run dist` сначала проверяет, что native-бинарник собран
    (`scripts/check-binary.mjs`), и кладёт в `Resources/bin/harness` сам бинарник из
    `harness-bootstrap/build/native/nativeCompile`, а не обёртку `bin/harness` из репозитория.
    В asar — только `out/` (main и preload используют лишь Electron и модули Node, renderer
    собран Vite), локали Chromium — en и ru. dmg arm64 собран и проверен по содержимому
    (около 205 МБ); приложение не подписано (`mac.identity: null`), про Gatekeeper — в
    `docs/desktop.md`. Цель AppImage в конфигурации есть, но native image не
    кросс-компилируется: собирать на Linux, эта сборка не проверялась. **e2e:** Playwright
    1.66 запускает собранное приложение через `_electron` против настоящего native-бинарника;
    фейковый провайдер — HTTP-сервер `e2e/fake-ollama.ts` (`/api/tags`, `/api/show`,
    `/api/ps`, `/api/generate`, потоковый `/api/chat` со сценарием: размышление и ответ,
    вызов `write_file`, подтверждение). Для изоляции в main добавлены переменные
    `HARNESS_DESKTOP_USER_DATA` (своя папка настроек) и `HARNESS_DESKTOP_LOGIN_SHELL=0` (не
    читать `~/.zshrc`). Три сценария: ответ со стримингом и размышлением; ход агента — карточка
    `write_file`, файл на диске, строка в «Результатах» и превью markdown; экран ошибки и
    «Файл не найден» в настройках при отсутствующем бинарнике. Без бинарника тесты
    пропускаются; `npm run e2e` не входит в `npm test`. 3 прогона подряд — 9/9 зелёных.
    **Документация:** `docs/desktop.md` (установка, ключ API, работа с приложением, горячие
    клавиши, настройки, ошибки, безопасность, разработка, тесты, сборка), раздел и ссылка в
    `README.md`, ссылка в ADR-007, команды в `harness-desktop/README.md`. `npm audit`
    сообщает об уязвимости moderate в `glob` внутри electron-builder (только время сборки,
    исправления без понижения мажорной версии нет).

## Протокол

Решения и их причины — [ADR-007](adr/ADR-007-desktop-stdio-json-rpc.md). Версия протокола —
`3`. Типы ниже — в нотации TypeScript, как в `src/shared/protocol.ts`; на Java им
соответствуют records в `in/rpc/dto`.

### Транспорт

- `harness serve --stdio`; stdin — запросы GUI, stdout — ответы и уведомления harness, stderr —
  диагностика (показывается на экране ошибки).
- Одно сообщение JSON-RPC 2.0 на строку, UTF-8, `\n`. Batch-запросы не поддерживаются.
- `id` — число, которое выбирает клиент. Уведомления harness — без `id`.
- Время — ISO-8601 в UTC, длительность — миллисекунды, идентификаторы сессий и ходов — UUIDv7
  строкой.

```text
→ {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2","client":"harness-desktop 0.1.0"}}
← {"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2","harnessVersion":"…",...}}
→ {"jsonrpc":"2.0","id":2,"method":"turn.send","params":{"text":"Объясни @README.md"}}
← {"jsonrpc":"2.0","id":2,"result":{"turnId":"0193..."}}
← {"jsonrpc":"2.0","method":"turn.content","params":{"turnId":"0193...","text":"Этот проект"}}
← {"jsonrpc":"2.0","method":"turn.complete","params":{"turnId":"0193...","status":"completed",...}}
```

### Общие типы

```ts
type Provider = 'ollama' | 'anthropic';
type Mode = 'chat' | 'agent';

interface SessionState {          // текущее состояние, как у ReplSession
  sessionId: string | null;
  title: string | null;
  cwd: string;
  provider: Provider;
  model: string;
  mode: Mode;
  thinkingEnabled: boolean;
  thinkingSupported: boolean;
  toolsSupported: boolean;
}

interface SessionSummary {        // SessionSummaryResult
  sessionId: string; title: string; provider: Provider; model: string;
  createdAt: string; messageCount: number;
}
```

### Запросы GUI → harness

| Метод | `params` | `result` | Use case |
|---|---|---|---|
| `initialize` | `{protocolVersion, client}` | `{protocolVersion, harnessVersion, providers: ProviderSummary[], state: SessionState}` | `ListProvidersQuery`, состояние |
| `shutdown` | — | `{}`, затем выход с кодом 0 | `CancelTurnUseCase`, закрытие MCP |
| `session.start` | `{cwd, provider?, model?, mode?}` | `SessionState` | `StartSessionUseCase` |
| `session.resume` | `{cwd, reference}` (id или префикс) | `SessionState` | `ResumeSessionUseCase` |
| `session.list` | `{cwd}` | `{sessions: SessionSummary[]}`, свежие сверху | `ListSessionsQuery` |
| `session.history` | `{sessionId}` | `{messages: HistoryMessage[]}` | `GetSessionHistoryQuery` |
| `session.purge` | `{cwd}` | `{deletedCount}` | `PurgeSessionsUseCase` (текущая сессия сохраняется) |
| `session.delete` | `{sessionId}` | `{sessionId}` | `DeleteSessionUseCase` (текущую сессию удалить нельзя — `300006`) |
| `session.compact` | — | `Compaction` | `CompactSessionUseCase` |
| `turn.send` | `{text, skill?, files?}` | `{turnId}` | chat → `SendMessageUseCase`, agent → `RunAgentTurnUseCase`; `@путь` разворачивает `FileMentionExpander`, он же прикладывает `files` — абсолютные пути из любой папки (протокол `4.3`) |
| `turn.cancel` | `{turnId}` | `{cancelled: boolean}` | `CancelTurnUseCase` |
| `provider.list` | — | `{providers: ProviderSummary[]}` | `ListProvidersQuery` |
| `provider.switch` | `{provider}` | `SessionState` (новая сессия) | `SwitchProviderUseCase` + `StartSessionUseCase` |
| `provider.definitions.list` | `{kind?}` | `{providers: ProviderDefinition[]}` (ключ — только `hasKey`, `keyHint`) | `ListProviderDefinitionsQuery` |
| `provider.presets.list` | `{kind?}` | `{presets: ProviderPreset[]}` | `ListProviderPresetsQuery` |
| `provider.save` | `{mode: 'create'\|'update', draft: ProviderDraft}` (единственное место с `apiKey`) | `ProviderDefinition`, затем `provider.changed` | `SaveProviderUseCase` |
| `provider.delete` | `{provider}` | `{provider, environmentRestored}`, затем `provider.changed` | `DeleteProviderUseCase` (провайдер сессии — `300011`) |
| `provider.test` | `{draft: ProviderDraft}` (без ключа — сохранённый) | `{provider, models, reply}` | `TestProviderUseCase` (неудача — `500004`) |
| `model.list` | `{prefix?}` | `{models: ModelSummary[]}` | `ListModelsQuery` |
| `model.switch` | `{model}` | `SessionState` | `SwitchModelUseCase` |
| `model.running` | `{prefix?}` | `{models: RunningModel[]}` | `ListRunningModelsQuery` (только ollama) |
| `model.stop` | `{target}` (имя или pid) | `{name, pid}` | `StopModelUseCase` (только ollama) |
| `thinking.toggle` | `{enabled}` | `{enabled}` | `ToggleThinkingUseCase` |
| `mode.set` | `{mode}` | `SessionState` | состояние сессии |
| `tools.list` | `{prefix?}` | `{tools: ToolSummary[]}` | `ListToolsQuery`, включая `mcp__*` |
| `context.usage` | — | `{usedTokens, budgetTokens, percent}` | `GetContextUsageQuery` |
| `answer.save` | `{path, skipCurrentTurn?}` | `{file, characters}` | `SaveAnswerUseCase` |

Методы, которым нужна текущая сессия (`session.compact`, `provider.switch`, `model.switch`,
`thinking.toggle`, `mode.set`, `context.usage`, `answer.save`), до `session.start` или
`session.resume` получают ошибку `300003`: GUI начинает сессию при выборе проекта. Методы
списков (`provider.list`, `model.list`, `model.running`, `model.stop`, `tools.list`) работают и
без сессии — с провайдером, выбранным при `initialize`.

Уточнения к таблице:

- `cwd` — абсолютный путь к существующей директории, иначе `-32602`. В `session.list` его можно
  опустить: тогда берётся директория текущего состояния.
- `session.start`: `provider`, `model`, `mode` по умолчанию — как у текущего состояния; новый
  провайдер приносит свою модель по умолчанию, если `model` не указан. Модель проверяется; если
  она не умеет thinking, он выключается. При ошибке любого шага состояние не меняется.
- `session.resume`: провайдер и модель — из сохранённой сессии, режим и thinking сохраняются;
  без `reference` — последняя сессия директории.
- `provider.switch` на уже активного провайдера ничего не меняет и сессию не начинает.
- `model.switch` на модель без инструментов возвращает режим `chat`; `mode.set` и
  `session.start` с `agent` на такой модели — ошибка `-32602`.
- `model.running` у Anthropic возвращает пустой список, `model.stop` — ошибку `300005`.
- `session.history` неизвестной сессии — `300003`; `sessionId` не UUID — `-32602`.
- `session.delete` работает и без начатой сессии; неизвестная сессия — `300003`, `sessionId` не
  UUID — `-32602`, текущая сессия — `300006`. Во время хода — `200002`.

Методы `provider.definitions.list`, `provider.presets.list`, `provider.save`, `provider.delete`,
`provider.test` работают и без сессии (протокол 2.1, ADR-011). Типы `ProviderDefinition`,
`ProviderPreset`, `ProviderDraft` — в `harness-desktop/src/shared/protocol.ts`; `kind` —
`ollama`, `anthropic` или `openai-compatible`. Ошибки настроек: `200007` (с причиной в тексте),
`200008` (id занят), `200009` (провайдер окружения), `300010` (не найден).

Методы `knowledge.*` и уведомления `knowledge.progress`, `knowledge.changed` — протокол 3
([ADR-012](adr/ADR-012-knowledge-base-rag.md), п. 8); типы — в том же `protocol.ts`. Без сессии
не работают только `knowledge.toggle` и `knowledge.addSession` без `sessionId`.

```ts
interface ProviderSummary {
  provider: Provider; kind: ProviderKind; displayName: string;
  available: boolean; active: boolean; defaultModel: string;
}
interface ModelSummary {
  name: string; parameterSize: string; quantization: string;
  thinkingSupported: boolean; toolsSupported: boolean; pid: number | null;
}
interface RunningModel {
  name: string; sizeBytes: number; vramBytes: number;
  contextLength: number | null; expiresAt: string | null; pid: number | null;
}
interface ToolSummary { name: string; description: string; source: 'builtin' | 'mcp'; server: string | null }
interface Compaction { compacted: boolean; summarized: boolean; tokensBefore: number; tokensAfter: number }
interface HistoryMessage {
  role: 'user' | 'assistant' | 'tool_result';   // system не отдаётся
  content: string;                               // ответ без маркера [cancelled]/[interrupted]
  toolCalls: { callId: string; name: string; arguments: string }[];
  toolCallId: string | null;
  toolName: string | null;
  toolError: boolean;                            // инструмент упал или остановлен
  status: 'completed' | 'cancelled' | 'interrupted' | null;  // как закончился ход, у assistant
}
```

### Уведомления harness → GUI

| Метод | `params` | Источник |
|---|---|---|
| `turn.thinking` | `{turnId, text}` | `TurnOutputPort.onThinking`, фрагмент |
| `turn.content` | `{turnId, text}` | `onContent`, фрагмент |
| `turn.toolCall` | `{turnId, callId, name, arguments}` (`arguments` — JSON-строка) | `onToolCall` |
| `turn.toolResult` | `{turnId, callId, name, ok, output, truncated, durationMs, diff?}` | `onToolResult`; `diff` — unified diff для `edit_file`, тогда `output` — строка `Edited <path>` |
| `turn.complete` | `{turnId, status, promptTokens, completionTokens, durationMs}` | `onComplete`; `status`: `completed`, `cancelled`, `interrupted`. Последнее уведомление хода: приходит, когда ход уже освободил сессию |
| `turn.error` | `{turnId, code, message}` | исключение во время хода; последнее уведомление хода, `turn.complete` после него не приходит |
| `session.compacted` | `Compaction` | `onCompaction`: автосжатие в конце хода, приходит до `turn.complete` |
| `mcp.status` | `{server, state, tools?, error?}`; `state`: `connecting`, `connected`, `failed` | подключение MCP-серверов в фоне; после ответа на `initialize` приходят накопленные состояния, затем изменения |
| `log` | `{level, message}`; `level`: `info`, `warn` | предупреждения для пользователя, не файловый лог |

### Ошибки

`error.code` — число, `error.message` — текст на русском для пользователя,
`error.data.harnessCode` — шестизначный код строкой (для ошибок harness).

| `code` | Когда |
|---|---|
| `-32700` | Строка не разбирается как JSON |
| `-32600` | Сообщение не по JSON-RPC 2.0 |
| `-32601` | Неизвестный метод |
| `-32602` | Неверные `params` |
| `-32603` | Внутренняя ошибка протокола |
| `-32002` | Запрос до `initialize` |
| `-32003` | Несовместимая мажорная версия протокола |
| `200001` | Превышен лимит агентного цикла (`AgentLimitExceededException`) |
| `200002` | Ход уже выполняется (новое `TurnInProgressException`) |
| `300001` | Модель не найдена у провайдера |
| `300002` | Модель не поддерживает thinking |
| `300003` | Сессия не найдена |
| `300004` | Нет ответа для сохранения |
| `300005` | Модель не загружена (`model.stop`) |
| `300006` | Текущую сессию удалить нельзя (`session.delete`) |
| `500001` | Провайдер недоступен по сети |
| `500002` | Ошибка ответа LLM |
| `500003` | Провайдер недоступен (нет ключа, нет модуля) |
| `999999` | Непредвиденная ошибка |

## Критерии готовности

- ✅ `harness serve --stdio` проходит native-тест, stdout содержит только валидный NDJSON.
- ✅ CLI/REPL работают как раньше, все существующие тесты зелёные.
- ✅ В приложении можно выбрать проект, начать и продолжить сессию, переключить провайдера и
  модель, получить потоковый ответ с thinking, остановить ход, в режиме agent увидеть вызовы
  инструментов с diff и открыть созданный файл в правой панели.
- ✅ Renderer не имеет доступа к Node, ключ API не покидает main-процесс и harness.
- ✅ Документация обновлена: `docs/desktop.md`, README, ADR-007.

Чем подтверждено: `NativeImageSmokeIT` (`-PincludeTags=native`, 9 тестов, в том числе
`serve`) и `./gradlew build`; Playwright e2e шага 11 — проект, сессия, потоковый ответ с
thinking, ход агента и файл в правой панели; ручные проверки шагов 8 и 9 с Ollama —
продолжение сессии, смена провайдера и модели, остановка хода, diff `edit_file`; настройки
renderer (`contextIsolation`, `sandbox`, CSP) и API preload — шаг 6.
