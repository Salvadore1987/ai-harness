# Промпт: десктоп-приложение Harness Desktop на Electron

> Промпт для Claude Code (или другого агента). Скопируйте всё ниже линии целиком.
> Макет интерфейса — [claude-ui-example.png](claude-ui-example.png).

---

## Роль и цель

Ты — senior full-stack инженер (Java 25 / Spring Boot 4.1 и TypeScript / Electron). Сделай
десктоп-приложение **Harness Desktop**: графический клиент к существующему CLI-агенту Harness
из этого репозитория. Приложение повторяет **компоновку** макета `docs/claude-ui-example.png`:
сайдбар слева, чат по центру, панель результатов справа, тёмная тема. Брендинг, логотипы и
названия Claude/Anthropic в интерфейсе не используй. Приложение называется Harness.

Пока проект не прочитан, код не пиши. Сначала изучи:

- `README.md`, `docs/usage.md`: возможности, команды REPL, конфигурация;
- `docs/java-ai-harness.md`: спецификация;
- `docs/adr/ADR-001` … `ADR-006`: архитектура (гексагональная, вариант B), native image,
  провайдеры в runtime;
- `harness-application/.../port/in/*`: use case'ы, которые будет вызывать GUI;
- `harness-application/.../dto/{command,query,result}`: входы и выходы;
- `harness-application/.../port/out/TurnOutputPort.java`: события стриминга хода;
- `harness-infrastructure/.../in/cli/*` (`ReplSession`, `TurnExecutor`,
  `SlashCommandDispatcher`, `HarnessCommand`, `PicocliRunner`) и
  `.../out/console/ConsoleTurnOutputAdapter.java`: как CLI сейчас связывает всё вместе.

## Ключевая проблема и решение

У Harness нет сетевого API, только REPL в терминале. GUI нужен машинный протокол. Решение:

1. **Новый входной адаптер в Java: `harness serve --stdio`.** Это подкоманда Picocli. Она
   читает со stdin и пишет в stdout **JSON-RPC 2.0, одно сообщение на строку (NDJSON)**.
   Сетевой порт не открывается, поэтому нет вопросов с безопасностью localhost и конфликтом
   портов. Процессом владеет Electron.
2. **Electron запускает бинарник `harness` (native image) дочерним процессом** и общается
   с ним по stdio. Renderer работает с типизированным API из preload через `contextBridge` и
   ничего не знает о процессе.

Перед реализацией оформи решение как **ADR-007 «Desktop-клиент и stdio JSON-RPC адаптер»**
в `docs/adr/`: контекст, рассмотренные варианты (stdio JSON-RPC, локальный HTTP+SSE,
WebSocket, запуск REPL под pty с разбором ANSI), решение, последствия для native image (AOT,
reflection-конфиг Jackson для DTO протокола).

## Часть 1. Java: адаптер `in/rpc`

### Размещение

- Пакет `dev.localllm.harness.infrastructure.in.rpc` в `harness-infrastructure`.
- Подпакеты: `dto/` (records запросов, ответов и уведомлений протокола), `mapper/`
  (MapStruct: протокол ↔ Command/Query/Result), `handlers/` (ошибки → JSON-RPC error,
  отдельный класс на тему, как `in/cli/handlers`).
- `ServeCommand` подключи к `HarnessCommand` через `addSubcommand`, как `list` и `ps`
  (ADR-003).
- `RpcTurnOutputAdapter implements TurnOutputPort` превращает события хода в уведомления
  JSON-RPC. Существующий `ConsoleTurnOutputAdapter` не трогай. Выбор адаптера вывода зависит
  от режима запуска: REPL или serve.

### Обязательные правила кода (глобальные правила проекта)

- Без `var`, только constructor injection, UUIDv7 для идентификаторов.
- Сервисы ядра принимают один `XxxCommand` / `XxxQuery`. RPC-слой собирает их из параметров
  запроса через MapStruct. Ручного маппинга в обработчиках нет.
- DTO — Java records без поведения, в `dto/`.
- Новые use case'ы, если понадобятся, добавляй в `harness-application` по тем же правилам и с
  unit-тестами на фейках портов (AAA).
- ArchUnit: `in.rpc` не зависит от `in.cli` и наоборот. Общий код (например, состояние
  сессии, которое сейчас живёт в `ReplSession`) вынеси в нейтральное место, а не копируй.
- Checkstyle, PMD, SpotBugs, NullAway, jacoco должны проходить: `./gradlew build`.

### Протокол (минимальный набор)

Запросы GUI → harness (`method`, `params` → `result`):

| Метод | Use case / действие |
|---|---|
| `initialize` | Версия протокола и harness, провайдеры, активные провайдер/модель/режим/thinking, `cwd` |
| `session.start` | `StartSessionUseCase` (`cwd`, `provider`, `model`, `mode`) |
| `session.resume` | `ResumeSessionUseCase` |
| `session.list` | `ListSessionsQuery` для `cwd`: id, заголовок (первое сообщение), время, провайдер, модель |
| `session.history` | Сообщения сессии для отрисовки: роли, текст, вызовы инструментов. Если нужного порта нет, добавь query |
| `session.purge` | `PurgeSessionsUseCase` |
| `session.compact` | `CompactSessionUseCase` |
| `turn.send` | `SendMessageUseCase` (chat) или `RunAgentTurnUseCase` (agent). Сразу возвращает `turnId`, ход идёт уведомлениями. Вложения `@путь` — тем же `FileMentionExpander`, что в CLI (вынеси его из `in/cli`) |
| `turn.cancel` | `CancelTurnUseCase` |
| `provider.list` / `provider.switch` | `ListProvidersQuery` / `SwitchProviderUseCase` |
| `model.list` / `model.switch` | `ListModelsQuery` / `SwitchModelUseCase` |
| `model.running` | `ListRunningModelsQuery` (только Ollama) |
| `thinking.toggle` | `ToggleThinkingUseCase` |
| `mode.set` | chat / agent |
| `tools.list` | `ListToolsQuery` (включая `mcp__*`) |
| `context.usage` | `GetContextUsageQuery` |
| `answer.save` | `SaveAnswerUseCase` |
| `shutdown` | Корректное завершение |

Уведомления harness → GUI (без `id`):

| Уведомление | Источник |
|---|---|
| `turn.thinking` `{turnId, text}` | `TurnOutputPort.onThinking` |
| `turn.content` `{turnId, text}` | `onContent` |
| `turn.toolCall` `{turnId, callId, name, arguments}` | `onToolCall` |
| `turn.toolResult` `{turnId, callId, ok, output, diff?}` | `onToolResult`; для `edit_file` — unified diff |
| `turn.complete` `{turnId, stats}` | `onComplete` (токены, длительность, причина остановки) |
| `turn.error` `{turnId, code, message}` | Ошибки хода (коды `HarnessException`) |
| `session.compacted` | `onCompaction` |
| `mcp.status` `{server, state, error?}` | Подключение MCP-серверов в фоне |
| `log` `{level, message}` | Предупреждения для пользователя (не файловый лог) |

Требования к протоколу:

- **stdout — только JSON-RPC.** Баннер, JLine, ANSI-цвета и `System.out` в режиме serve
  запрещены. Логи по-прежнему идут в `~/.harness/logs/harness.log`. Проверь это тестом.
- В каждом сообщении есть поле `protocolVersion`, либо оно согласуется в `initialize`.
- Ошибки — объект JSON-RPC `error` с `code` из `HarnessException` и понятным текстом на
  русском, как в CLI. Ключ API в ошибки и логи не попадает.
- Одновременно идёт один ход на процесс. `turn.send` во время хода получает ошибку «ход уже
  выполняется».
- Закрытие stdin (смерть Electron) отменяет ход, завершает MCP-клиенты и процесс.
- Native image: DTO протокола зарегистрированы для Jackson (reflection hints). Native-тест
  (`-PincludeTags=native`) прогоняет `initialize` → `turn.send` против фейка или WireMock.

### Тесты Java

- Unit: мапперы, диспетчер методов, `RpcTurnOutputAdapter`, обработчики ошибок.
- Интеграционный: поднять `serve` на пайпах, отправить NDJSON-скрипт, сверить поток
  уведомлений. LLM замокан через WireMock, как в существующих тестах.
- ArchUnit на новые границы.

## Часть 2. Electron-приложение

### Размещение и стек

- Каталог `harness-desktop/` в корне репозитория, вне Gradle.
- Electron (последняя стабильная) + **electron-vite** + **React 19 + TypeScript (strict)**.
- Стили — Tailwind CSS, состояние — Zustand. Markdown — `react-markdown` + `remark-gfm`,
  подсветка кода — Shiki, иконки — `lucide-react`.
- Сборка дистрибутива — electron-builder (macOS dmg; Linux AppImage по возможности). Бинарник
  `harness` берётся из `bin/harness` и кладётся в `extraResources`. В dev-режиме путь задаётся
  `HARNESS_BIN`, по умолчанию `../bin/harness`.
- Линтинг и проверки: ESLint + Prettier, `tsc --noEmit`, Vitest для логики, Playwright
  (`_electron`) для e2e против harness с фейковым провайдером.

### Процессы и безопасность

- **main**: `HarnessProcess` — spawn, построчный разбор NDJSON, сопоставление `id` ↔ Promise,
  рассылка уведомлений, перезапуск при падении с сообщением в UI, `shutdown` при выходе.
  Переменные окружения (`ANTHROPIC_API_KEY`, `HARNESS_*`) наследуются от login-shell
  пользователя: на macOS GUI-приложения не видят `.zshrc`, поэтому сними окружение через
  `zsh -ilc env` один раз при старте.
- **preload**: `contextBridge.exposeInMainWorld('harness', api)`. Каждый метод протокола —
  типизированная функция, плюс `on(event, cb)` для уведомлений. Сырой `ipcRenderer` наружу не
  отдавай.
- **renderer**: `contextIsolation: true`, `sandbox: true`, `nodeIntegration: false`, строгий
  CSP, `setWindowOpenHandler` открывает внешние ссылки в системном браузере.
- Типы протокола описаны один раз в `src/shared/protocol.ts` и используются в main, preload и
  renderer.
- Ключ API никогда не передаётся в renderer.

### Интерфейс (по макету)

Тёмная тема: фон `#1f1f1f`, сайдбар чуть темнее, тонкие разделители, системный шрифт, моноширинный
шрифт для кода. Три колонки, ширина боковых колонок меняется перетаскиванием и запоминается.

**Левый сайдбар**

- `+ New`: новая сессия в текущем проекте (`session.start`). `⌘N`.
- `Search`: поиск по заголовкам сессий (`⌘K`), командная палитра со всеми действиями
  (аналоги slash-команд).
- `Projects`: рабочие директории (`cwd`). Добавляются через системный диалог выбора папки,
  список хранит Electron (`app.getPath('userData')`). Активный проект определяет `cwd` сессий.
- `Pinned`: закреплённые сессии (хранит клиент).
- `Recents`: `session.list` активного проекта, свежие сверху. По наведению — меню `…`:
  закрепить, переименовать (локальный заголовок), удалить. Иконка у сессии показывает
  провайдера.
- Внизу: индикатор провайдера и его доступности (`provider.list`), кнопка настроек.

**Центр: чат**

- Сообщения пользователя и ассистента. Markdown с таблицами, инлайн-кодом и блоками кода
  (подсветка, кнопка копирования, язык в шапке).
- Thinking — сворачиваемый блок «Размышления» над ответом. Пока идёт стрим, он развёрнут,
  после хода свёрнут. Учитывай `thinking.toggle` и то, что у Claude thinking скрывается, но
  не выключается.
- Вызовы инструментов — карточки, как карточка «Vpn clients remove · Code · SH» на макете:
  иконка, имя (`read_file`, `run_command`, `mcp__…`), аргумент, статус (выполняется ✓ ✗).
  Разворачиваются: вывод инструмента; для `edit_file` — цветной diff.
- Под ответом ассистента — строка действий: копировать, повторить (отправить предыдущий запрос
  ещё раз), сохранить в файл (`answer.save`), время («2 hours ago»). Лайки и озвучку из макета
  не делай.
- Автопрокрутка во время стрима. Если пользователь прокрутил вверх, автопрокрутка
  останавливается, появляется кнопка «вниз».
- Плашка о сжатии истории (`session.compacted`) прямо в ленте.

**Композер (низ центра)**

- Многострочное поле «Reply». `Enter` — отправить, `Shift+Enter` — новая строка. Пока идёт
  ход, кнопка превращается в «Стоп» (`turn.cancel`), `Esc` тоже останавливает.
- `+` — приложить файл из проекта (диалог выбора, путь относительно `cwd` вставляется как
  `@путь`). Ввод `@` открывает автодополнение путей проекта.
- Ввод `/` открывает меню команд, аналог slash-команд REPL.
- Нижняя строка-статус, как «Opus 5.5 · Medium · Auto» на макете, только кликабельные
  селекторы: **провайдер** (ollama / anthropic, недоступный — серый с подсказкой), **модель**
  (`model.list`), **режим** chat / agent, **thinking** on/off. Справа — индикатор контекста
  (`context.usage`, кольцо с процентом, подробности по наведению).
- Смена провайдера начинает новую сессию, как в CLI. Перед этим нужно подтверждение.
- В режиме agent над композером — предупреждение «Инструменты выполняются без подтверждения»
  и путь `cwd`.

**Правая панель**

- Секция **Outputs**: файлы, которые агент создал или изменил в этой сессии (`write_file`,
  `edit_file`, `save_answer`), собираются из `turn.toolCall` / `turn.toolResult`. Клик
  открывает превью в той же панели (код с подсветкой, markdown, diff) и кнопку «Открыть в
  Finder».
- Секция **Context**: занятость окна, кнопка «Сжать» (`session.compact`).
- Секция **Tools**: список инструментов и состояние MCP-серверов (`tools.list`,
  `mcp.status`).
- Пустое состояние: «Откройте файл, чтобы увидеть его здесь». Плитки «Docs / Sheets / Slides /
  Browser» из макета **не реализуй**: в harness их нет.
- Панель скрывается `⌘B`.

**Прочее**

- Окно настроек: путь к бинарнику, стартовый провайдер, показ thinking, тема (только тёмная
  на первом этапе). Секреты здесь не храни: только подсказка, что `ANTHROPIC_API_KEY`
  задаётся в окружении.
- Экран ошибки, если бинарник не найден или процесс упал: текст из stderr и кнопка
  «Перезапустить».
- Горячие клавиши: `⌘N`, `⌘K`, `⌘B`, `⌘,`, `Esc`.

## План работы

Работай **строго по шагам**. После каждого шага: `./gradlew build` и (для шагов Electron)
`npm run lint && npm run typecheck && npm test` зелёные; коммит в формате Conventional
Commits (`type(scope): subject`); push; затем остановись и жди подтверждения.

1. ADR-007 и `docs/desktop-plan.md` с этим планом и схемой протокола.
2. Java: вынести общее состояние сессии и `FileMentionExpander` из `in/cli` в нейтральное
   место без изменения поведения CLI. ArchUnit.
3. Java: каркас `in/rpc` — `ServeCommand`, NDJSON-транспорт, `initialize`, `shutdown`,
   обработчики ошибок, гарантия чистого stdout.
4. Java: сессии, провайдеры, модели, режим, thinking, контекст, инструменты (запросы без
   стриминга).
5. Java: `turn.send` / `turn.cancel` и `RpcTurnOutputAdapter`, интеграционный тест на пайпах,
   native-тест и reflection hints.
6. Electron: каркас `harness-desktop` (electron-vite, React, TS, Tailwind, ESLint, Vitest),
   `HarnessProcess`, preload API, `protocol.ts`.
7. Electron: трёхколоночный layout и сайдбар (проекты, recents, pinned, поиск).
8. Electron: чат — стриминг, markdown, thinking, карточки инструментов, diff, отмена.
9. Electron: композер — `@`-вложения, `/`-команды, селекторы провайдера, модели, режима и
   thinking, индикатор контекста.
10. Electron: правая панель (Outputs с превью, Context, Tools), настройки, экран ошибки.
11. Сборка дистрибутива (electron-builder с `bin/harness` в ресурсах), e2e на Playwright,
    документация `docs/desktop.md` и раздел в `README.md`.

## Критерии готовности

- `harness serve --stdio` проходит native-тест, stdout содержит только валидный NDJSON.
- CLI/REPL работают как раньше, все существующие тесты зелёные.
- В приложении можно: выбрать проект, начать и продолжить сессию, переключить провайдера и
  модель, получить потоковый ответ с thinking, остановить ход, в режиме agent увидеть вызовы
  инструментов с diff и открыть созданный файл в правой панели.
- Renderer не имеет доступа к Node, ключ API не покидает main-процесс и harness.
- Документация обновлена: `docs/desktop.md`, README, ADR-007.

## Чего не делать

- Не добавлять HTTP-сервер в harness и не открывать сетевые порты.
- Не разбирать ANSI-вывод REPL.
- Не дублировать бизнес-логику в TypeScript: история, сжатие, сессии и инструменты остаются в
  harness.
- Не копировать бренд, логотипы и тексты Claude: макет — только ориентир по компоновке.
