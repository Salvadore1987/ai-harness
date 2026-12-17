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

1. **План и ADR-007.**
   - ✅ `docs/desktop-plan.md` — этот план.
   - [ ] `docs/adr/ADR-007-desktop-stdio-json-rpc.md`: контекст, варианты (stdio JSON-RPC,
     HTTP+SSE, WebSocket, pty + ANSI), решение, последствия для native image (AOT,
     reflection-конфиг Jackson для DTO протокола).
   - [ ] Схема протокола в этом файле (раздел «Протокол» ниже): методы, параметры, ответы,
     уведомления, коды ошибок.

2. **Java: нейтральное состояние сессии.**
   - [ ] Вынести состояние сессии из `ReplSession` (провайдер, модель, режим, thinking,
     текущая сессия, `cwd`) в пакет, общий для `in/cli` и будущего `in/rpc`.
   - [ ] Вынести `FileMentionExpander` из `in/cli`; `FileMentionCompleter` (JLine) остаётся
     в CLI.
   - [ ] ArchUnit: `in.rpc` ↛ `in.cli`, `in.cli` ↛ `in.rpc`.
   - [ ] Поведение CLI не меняется: существующие тесты зелёные без правок ожиданий.

3. **Java: каркас `in/rpc`.**
   - [ ] `ServeCommand` (`serve --stdio`), подключён к `HarnessCommand` через
     `addSubcommand`.
   - [ ] NDJSON-транспорт: чтение stdin построчно, запись в stdout под блокировкой,
     сопоставление `id`.
   - [ ] Диспетчер методов; `initialize` (версии протокола и harness, провайдеры, активные
     провайдер / модель / режим / thinking, `cwd`) и `shutdown`.
   - [ ] `handlers/`: `HarnessException` → JSON-RPC `error` с кодом и текстом на русском,
     по классу на тему; ключ API в ошибки и логи не попадает.
   - [ ] Чистый stdout: без баннера, JLine и ANSI; тест, что в stdout только валидный NDJSON.
   - [ ] Закрытие stdin завершает процесс.

4. **Java: запросы без стриминга.**
   - [ ] `session.start`, `session.resume`, `session.list`, `session.purge`,
     `session.compact`.
   - [ ] `session.history`: новый query в `harness-application`, если подходящего порта нет
     (роли, текст, вызовы инструментов), с unit-тестами на фейках.
   - [ ] `provider.list` / `provider.switch`, `model.list` / `model.switch`, `model.running`.
   - [ ] `thinking.toggle`, `mode.set`, `tools.list`, `context.usage`, `answer.save`.
   - [ ] MapStruct-мапперы протокол ↔ Command/Query/Result; unit-тесты мапперов и диспетчера.

5. **Java: ход и стриминг.**
   - [ ] `turn.send` (chat → `SendMessageUseCase`, agent → `RunAgentTurnUseCase`) сразу
     возвращает `turnId`; `@путь` разворачивается `FileMentionExpander`.
   - [ ] `turn.cancel`; второй `turn.send` во время хода — ошибка «ход уже выполняется».
   - [ ] `RpcTurnOutputAdapter`: `turn.thinking`, `turn.content`, `turn.toolCall`,
     `turn.toolResult` (unified diff для `edit_file`), `turn.complete`, `turn.error`,
     `session.compacted`.
   - [ ] Уведомления `mcp.status` и `log`.
   - [ ] Закрытие stdin отменяет ход и завершает MCP-клиенты.
   - [ ] Интеграционный тест: `serve` на пайпах, NDJSON-скрипт, сверка потока уведомлений,
     LLM через WireMock.
   - [ ] Reflection hints для DTO протокола; native-тест (`-PincludeTags=native`):
     `initialize` → `turn.send`.

6. **Electron: каркас `harness-desktop`.**
   - [ ] electron-vite, React 19, TypeScript strict, Tailwind, Zustand, ESLint + Prettier,
     Vitest.
   - [ ] `src/shared/protocol.ts`: типы протокола, общие для main, preload и renderer.
   - [ ] `HarnessProcess` (main): spawn `HARNESS_BIN` (по умолчанию `../bin/harness`), разбор
     NDJSON, `id` ↔ Promise, рассылка уведомлений, перезапуск при падении, `shutdown` при
     выходе.
   - [ ] Окружение login-shell (`zsh -ilc env`) один раз при старте.
   - [ ] Preload: `contextBridge.exposeInMainWorld('harness', api)`, типизированные методы и
     `on(event, cb)`; сырой `ipcRenderer` наружу не отдаётся.
   - [ ] Окно: `contextIsolation`, `sandbox`, без `nodeIntegration`, CSP,
     `setWindowOpenHandler` → системный браузер.
   - [ ] Vitest: разбор NDJSON и сопоставление ответов.

7. **Electron: layout и сайдбар.**
   - [ ] Три колонки, ширина боковых меняется перетаскиванием и запоминается.
   - [ ] Проекты: добавление через диалог выбора папки, хранение в `userData`, активный
     проект задаёт `cwd`.
   - [ ] Новая сессия (`⌘N`), «Недавние» из `session.list`, «Закреплённые» (хранит клиент),
     меню `…`: закрепить, переименовать локально, удалить.
   - [ ] Поиск и палитра команд (`⌘K`).
   - [ ] Индикатор провайдера и его доступности, кнопка настроек.

8. **Electron: чат.**
   - [ ] Стриминг ответа, markdown (`react-markdown` + `remark-gfm`), блоки кода с Shiki,
     языком и кнопкой копирования.
   - [ ] Блок «Размышления»: развёрнут во время стрима, свёрнут после хода.
   - [ ] Карточки инструментов со статусом; вывод и цветной diff по раскрытию.
   - [ ] Строка действий: копировать, повторить, сохранить (`answer.save`), время.
   - [ ] Автопрокрутка с остановкой при ручной прокрутке и кнопкой «вниз».
   - [ ] Плашка `session.compacted`; отмена хода.

9. **Electron: композер.**
   - [ ] `Enter` — отправить, `Shift+Enter` — перенос; «Стоп» и `Esc` во время хода.
   - [ ] `+` и автодополнение `@` для файлов проекта.
   - [ ] Меню `/` — аналог slash-команд REPL.
   - [ ] Селекторы провайдера (смена — с подтверждением и новой сессией), модели, режима,
     thinking; кольцо `context.usage`.
   - [ ] Предупреждение режима agent с путём `cwd`.

10. **Electron: правая панель, настройки, ошибки.**
    - [ ] «Результаты»: файлы из `write_file`, `edit_file`, `save_answer`; превью (код,
      markdown, diff) и «Открыть в Finder».
    - [ ] «Контекст» с кнопкой «Сжать»; «Инструменты» и статусы MCP.
    - [ ] Пустое состояние панели; скрытие `⌘B`.
    - [ ] Окно настроек (`⌘,`): путь к бинарнику, стартовый провайдер, показ thinking, тема;
      подсказка про `ANTHROPIC_API_KEY`.
    - [ ] Экран ошибки: stderr процесса и «Перезапустить».

11. **Дистрибутив, e2e, документация.**
    - [ ] electron-builder: macOS dmg (Linux AppImage по возможности), `bin/harness` в
      `extraResources`.
    - [ ] Playwright (`_electron`) e2e против harness с фейковым провайдером.
    - [ ] `docs/desktop.md`, раздел в `README.md`.

## Протокол

Заполняется на шаге 1 вместе с ADR-007.

## Критерии готовности

- [ ] `harness serve --stdio` проходит native-тест, stdout содержит только валидный NDJSON.
- [ ] CLI/REPL работают как раньше, все существующие тесты зелёные.
- [ ] В приложении можно выбрать проект, начать и продолжить сессию, переключить провайдера и
  модель, получить потоковый ответ с thinking, остановить ход, в режиме agent увидеть вызовы
  инструментов с diff и открыть созданный файл в правой панели.
- [ ] Renderer не имеет доступа к Node, ключ API не покидает main-процесс и harness.
- [ ] Документация обновлена: `docs/desktop.md`, README, ADR-007.
