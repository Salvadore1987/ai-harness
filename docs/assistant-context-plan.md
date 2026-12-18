# План: экспорт, память, INIT.md и skills

Продолжение [desktop-chats-plan.md](desktop-chats-plan.md). Протокол —
[desktop-plan.md#протокол](desktop-plan.md#протокол), архитектура —
[ADR-001](adr/ADR-001-architecture.md) и [ADR-007](adr/ADR-007-desktop-stdio-json-rpc.md),
сохранение ответов — [ADR-004](adr/ADR-004-saving-answers.md). Общие правила и Definition of
Done — как в [implementation-plan.md](implementation-plan.md).

Шаги выполняются строго по одному. После каждого шага: `./gradlew build`,
`npm run lint && npm run typecheck && npm test` (и `npm run e2e` для шагов, меняющих
сценарии) зелёные, коммит в формате Conventional Commits, push, затем остановка до
подтверждения. Выполненные пункты отмечаются ✅ вместо `[ ]`.

## Цель

1. **Экспорт.** Сессию (чат или сессию проекта) можно выгрузить в Markdown и PDF. Сейчас есть
   только `/save` для одного ответа; `/export` числится в сквозных задачах
   [implementation-plan.md](implementation-plan.md).
2. **Память.** Долговременные факты о пользователе и проекте, которые модель видит в каждой
   новой сессии. Сейчас «память» в коде — только история сессии (JSONL).
   - Включена **по умолчанию** для любого чата и сессии проекта.
   - Выключается глобально (настройки) и для отдельной сессии (switch).
   - Экспортируется в Markdown и PDF — отдельно и разделом экспорта сессии.
3. **`INIT.md` и `/init`.** Файл правил проекта по образцу `CLAUDE.md`: правила учитываются в
   каждом ходе. `/init` изучает проект и создаёт (или дополняет) `INIT.md`.
4. **Skills.** Переиспользуемые инструкции в формате `SKILL.md` (совместим с Claude Code):
   модель видит их список и загружает нужный инструментом `skill`; пользователь вызывает
   skill командой `/<имя>`.

## Общая основа: контекст промпта

Правила, skills и память — это текст, который harness подставляет в системное сообщение
каждого хода. Вместо трёх независимых вставок вводится один сборщик:

```
SystemPromptBuilder (application)
  1. базовый промпт режима (agent — текущий SYSTEM_PROMPT + cwd; chat — короткий)
  2. правила: ~/.harness/INIT.md, затем <проект>/INIT.md          ← шаг 2
  3. skills: список «имя — описание»                               ← шаг 7
  4. память: общие, затем проектные записи с id                    ← шаг 5
  5. сводка компакции (как сейчас)
```

- Собирается заново каждый ход и **не сохраняется** в JSONL: правка `INIT.md`, skill или
  памяти действует со следующего хода.
- Каждый раздел — отдельный порт (`InstructionsPort`, `SkillCatalogPort`, `MemoryPort`) и
  свой лимит символов; превышение обрезается с пометкой для модели.
- `context.usage` показывает размер каждого раздела: пользователь видит, сколько окна съели
  правила, skills и память.
- Порядок задаёт приоритет: правила пользователя (`INIT.md`) выше памяти, которую пишет модель.

## Решения

### Экспорт

| Вопрос | Решение | Почему |
|---|---|---|
| Где собирается Markdown | Java: `ExportSessionService` строит модель расшифровки, адаптер `MarkdownTranscriptAdapter` (порт `TranscriptRendererPort`) делает текст. Им пользуются CLI `/export` и RPC `session.export` | Один формат для CLI и GUI; разбор JSONL не дублируется в клиенте |
| Где делается PDF | Desktop: main рендерит Markdown от `session.export` в скрытом `BrowserWindow` (`react-markdown` + `remark-gfm`, подсветка, печатный CSS, светлая тема) и вызывает `webContents.printToPDF` | Кириллица, таблицы, код — из Chromium; в Java не нужна PDF-библиотека с её проблемами native image ([ADR-002](adr/ADR-002-native-image.md)) и шрифтов |
| PDF в CLI | Вне рамок: `/export` пишет `.md` | Конвертация — внешними средствами (`pandoc`) |
| Состав экспорта | Заголовок, метаданные (провайдер, модель, `cwd`, даты), сообщения и ответы; вызовы инструментов — свёрнутым списком; компакция — отметкой со сводкой. Параметры `includeThinking` (нет), `includeTools` (да), `includeMemory` (нет) | Полезный по умолчанию документ, детали — по запросу |

### Память

| Вопрос | Решение | Почему |
|---|---|---|
| Области | **Общая** (`global`) — видна везде; **проектная** (`project` + `cwd`) — только сессиям проекта. Чат видит общую, сессия проекта — общую и свою | Факты о пользователе нужны везде, факты о проекте не протекают в другие проекты |
| Хранение | `<HARNESS_HOME>/memory.jsonl`: строка на запись `{id, scope, cwd, text, createdAt, updatedAt}`, удаление — надгробие `{id, deleted: true}`, файл периодически переписывается | Рядом с сессиями, тот же подход, что у JSONL-сессий; в папку проекта harness не пишет |
| Идентификатор | UUIDv7 | Стандарт проекта |
| Запись | Модель: инструменты `memory_save(text, scope)`, `memory_forget(id)`. Пользователь: `/remember`, `/forget`, `/memory`, раздел «Память» в настройках GUI | Выбранный вариант «инструмент + вручную»; автоизвлечение — лишний запрос к локальной модели |
| Лимит в промпте | `harness.memory.max-chars` (4000), сверх — самые новые записи | Небольшие окна локальных моделей |
| Глобальный switch | `harness.memory.enabled` (`true`), `--no-memory`; в GUI `prefs.memoryEnabled` (`true`) → `session.start {memory}` | «Глобально + на сессию» |
| Switch сессии | `memory.toggle`, `/memory on\|off`, switch в шапке и на вкладке «Контекст»; строка `settings {memoryEnabled}` в JSONL, восстанавливается при `resume` | Как `thinking.toggle`; переживает перезапуск |
| Выключенная память | Не подставляется в промпт, инструменты памяти не передаются; записи не удаляются | Switch управляет использованием, не данными |

### INIT.md и `/init`

| Вопрос | Решение | Почему |
|---|---|---|
| Файлы правил | `~/.harness/INIT.md` (`<HARNESS_HOME>/INIT.md`) — для всех сессий и чатов; `<cwd проекта>/INIT.md` — для сессий проекта. Без поиска по родительским папкам и без импорта `@файлов` | Выбранная схема «глобальный + проект», как `~/.claude/CLAUDE.md` и `CLAUDE.md` проекта; просто и предсказуемо |
| Чаты | Видят только глобальный `INIT.md` | Папка чатов — служебная, проектных правил у неё нет |
| Лимит | `harness.instructions.max-chars` (8000) на оба файла; превышение — обрезка и предупреждение в CLI/GUI | Правила не должны вытеснять разговор |
| Как работает `/init` | Ход агента со встроенным промптом: изучить проект (`list_dir`, `glob`, `read_file`, `grep`) и записать `INIT.md` — назначение, сборка/запуск/тесты, структура, соглашения, чего не делать. Если `INIT.md` уже есть — дополнить, не стирая правила пользователя | Выбранный вариант «агент + шаблон»; как `/init` Claude Code |
| Модель без инструментов | `/init` создаёт шаблон `INIT.md` с разделами для ручного заполнения и сообщает об этом | Команда работает с любой моделью |
| `/init` в чате | Ошибка «`/init` — только в проекте»; глобальный `INIT.md` правится вручную (`/init --global` открывает путь) | У чатов нет проекта |
| `/init` в режиме `chat` проекта | Ход выполняется в `agent` независимо от текущего режима, режим сессии не меняется | Без инструментов изучить проект нельзя |
| Протокол | `project.init {}` → `{turnId, outcome, path}`, поток — обычные уведомления хода; без инструментов `turnId = null` | Desktop показывает ход как обычный ответ |
| Видимость | `context.usage`: `instructions: {scope, path, chars, truncated}[]` и `sections: {kind, tokens}[]`; `/init status` и `/context` в CLI | Пользователь видит, какие правила действуют и сколько окна они занимают |

### Skills

| Вопрос | Решение | Почему |
|---|---|---|
| Формат | Папка `<name>/SKILL.md`: YAML-frontmatter `name` (`[a-z0-9-]{1,64}`), `description` (≤ 1024 символов, обязательно), тело — инструкции; рядом — любые файлы | Совместимость с Claude Code: готовые skills копируются без правок |
| Где ищутся | `~/.harness/skills/` и `<cwd проекта>/.harness/skills/`; проектный skill перекрывает глобальный с тем же именем. Чаты — только глобальные | Выбранный вариант «глобальные + проект» |
| Обнаружение | Сканирование при каждом ходе (с кешем по mtime папок); ошибки разбора — предупреждение, skill пропускается | Новый skill работает без перезапуска |
| Раскрытие | В промпте — только список «имя — описание» (лимит `harness.skills.max-chars`, 4000). Инструмент `skill(name)` возвращает тело `SKILL.md`, абсолютный путь папки и список её файлов; остальные файлы модель читает `read_file` (в `agent`) | Progressive disclosure: десятки skills почти не занимают окно |
| Skills в режиме `chat` | Инструмент `skill` разрешён в узком цикле `chat` вместе с инструментами памяти (только чтение `SKILL.md`, без доступа к файлам) | Выбранный вариант «да, глобальные» |
| Вызов пользователем | `/<имя> [аргументы]`: тело skill подставляется перед текстом хода как инструкция; встроенные команды важнее одноимённых skills (тогда — `/skill <имя>`). `/skills` — список с источником | Как в Claude Code |
| Безопасность | Skill — только текст: сам ничего не выполняет. Скрипты skill запускаются только через `run_command` агента по существующим правилам. Проектные skills и `INIT.md` из чужих репозиториев — инструкции для модели, о чём сказано в документации | Не добавлять новый канал исполнения кода |
| Протокол | `skills.list {cwd?}` → `{skills: {name, description, source, path}[]}`; `turn.send` + `skill?: string` | Палитра и автодополнение `/` в GUI |

### Узкий цикл инструментов в режиме `chat`

Память и skills требуют инструментов в чате, где файлов и инструментов нет
([desktop-chats-plan.md](desktop-chats-plan.md)). Решение: если у модели `toolsSupported` и
есть хотя бы один включённый «контекстный» инструмент (`memory_save`, `memory_forget`,
`skill`), ход `chat` идёт через цикл вызова инструментов **только с ними** (лимит шагов как у
агента). Ни один из них не читает и не пишет файлы проекта или папку чатов. Без поддержки
инструментов — обычный стриминг; память и список skills тогда только читаются.

### Изменения протокола

`PROTOCOL_VERSION` → `'2'`, desktop проверяет версию при `initialize`.

| Метод / уведомление | Параметры → результат |
|---|---|
| `session.start` | + `memory?: boolean` |
| `SessionState` | + `memoryEnabled` |
| `context.usage` | + `sections: {kind, tokens}[]`, `instructions: {scope, path, chars, truncated}[]` |
| `session.export` | `{sessionId?, path?, includeThinking?, includeTools?, includeMemory?}` → `{markdown, path \| null}` |
| `memory.list` / `add` / `update` / `delete` | `{cwd?}` → `{entries}`; `{text, scope?, cwd?}` → `MemoryEntry`; `{id, text}` → `MemoryEntry`; `{id}` → `{id}`. `MemoryEntry`: `{id, shortId, scope, project \| null, text, createdAt, updatedAt}` |
| `memory.toggle` | `{enabled}` → `{enabled}` |
| `memory.export` | `{cwd?, path?}` → `{markdown, path \| null}` |
| `project.init` | `{}` → `{turnId \| null, outcome, path}` |
| `skills.list` | `{cwd?}` → `{skills}` |
| `turn.send` | + `skill?: string` |
| уведомление `memory.changed` | `{entry, action: 'saved' \| 'forgotten'}` |

## Вне рамок

Импорт памяти и сессий; поиск по памяти и эмбеддинги; автоизвлечение фактов; синхронизация
между машинами; PDF из CLI; экспорт нескольких сессий одним файлом; поиск `INIT.md` по
родительским папкам и импорт `@файлов` из него; чтение `AGENTS.md`/`CLAUDE.md`; папки skills
Claude Code (`~/.claude/skills`); установка skills из сети; `allowed-tools` и другие поля
frontmatter, кроме `name` и `description` (читаются, но игнорируются).

## Задачи

0. ✅ **План и ADR.**
   - ✅ `docs/assistant-context-plan.md` — этот план.
   - ✅ `docs/adr/ADR-008-long-term-memory.md`.
   - ✅ `docs/adr/ADR-009-session-export.md`; ссылка из ADR-004.
   - ✅ `docs/adr/ADR-010-project-rules-and-skills.md`: `INIT.md`, skills, сборщик промпта,
     узкий цикл инструментов в `chat`.

1. ✅ **Экспорт сессии в Markdown (Java, CLI, RPC).**
   - ✅ Application: `ExportSessionUseCase`, `ExportSessionCommand`, `ExportSessionService`,
     `SessionTranscript`, порт `TranscriptRendererPort`, `ExportedSessionResult`, MapStruct.
     Полная запись сессии — через новый порт `SessionTranscriptPort`
     (`JsonlSessionTranscriptAdapter`): `ConversationPort.history` скрывает сжатые сообщения и
     размышления. Пустая сессия — `NothingToExportException` (`300009`).
   - ✅ Infrastructure: `MarkdownTranscriptAdapter`; запись — через `AnswerFilePort` (имя по
     умолчанию `session-<дата>-<время>.md`).
   - ✅ CLI: `/export [файл] [--thinking] [--no-tools]`; RPC `session.export`.
   - ✅ Тесты: сервис (AAA, фейки `SessionTranscriptPort` и рендера), golden-файл рендера (инструменты,
     компакция, размышления), RPC.

2. ✅ **Сборщик промпта и `INIT.md` (Java, CLI, RPC).**
   - ✅ `SystemPromptBuilder` вместо сборки в `AgentLoopService`; системное сообщение и в
     `SendMessageService` (`chat`); разделы — с лимитами. Режим хода — `PromptMode`.
   - ✅ `InstructionsPort` + `FileInstructionsAdapter`: глобальный и проектный `INIT.md`,
     `harness.instructions.max-chars` (`HARNESS_INSTRUCTIONS_MAX_CHARS`); у папки чатов и
     `HARNESS_HOME` проектного файла нет.
   - ✅ Разбивка по разделам и файлы правил в `context.usage` (вместо `SessionState`, см.
     ADR-010); `/init status`, разбивка в `/context`.
   - ✅ Тесты: порядок разделов, обрезка, чат без проектного `INIT.md`, правка файла
     видна со следующего хода, адаптер файлов, CLI и RPC.

3. ✅ **Команда `/init` (Java, CLI, RPC).**
   - ✅ `InitProjectUseCase`, `InitProjectCommand`, `InitProjectService`: ход агента со
     встроенным промптом (создать или дополнить `INIT.md`) независимо от режима сессии;
     шаблон для модели без инструментов; ошибка в чате (`200003`). Файл проекта находит
     `LocateProjectRulesQuery`, чтобы RPC отказывал в чате до начала хода.
   - ✅ CLI: `/init`, `/init --global` (путь глобального файла), автодополнение имени команды;
     RPC `project.init` → `{turnId | null, outcome, path}`.
   - ✅ Тесты: фейковая модель получает запрос на `INIT.md`; шаблон без инструментов;
     существующий файл дополняется и не перезаписывается шаблоном; отказ в чате; CLI и RPC;
     live-тест с Ollama (`@Tag("live")`).

4. ✅ **Хранилище памяти и ручное управление (Java, CLI, RPC).**
   - ✅ Application: `MemoryEntry`, `MemoryId`, `MemoryScope`, `MemoryPort`,
     `ProjectDirectoryPort`; `AddMemoryUseCase`, `UpdateMemoryUseCase`,
     `DeleteMemoryUseCase`, `ListMemoryQuery`, `ExportMemoryUseCase` (пишет файл, поэтому
     сценарий, а не запрос); общие правила — `MemoryCatalog`.
   - ✅ Infrastructure: `JsonlMemoryAdapter` (надгробия, переписывание, блокировка через
     `memory.jsonl.lock`), `MarkdownMemoryAdapter`, `ProjectDirectoryAdapter`.
   - ✅ CLI: `/memory`, `/memory export [файл]`, `/remember [--project] <текст>`,
     `/forget <id>` (полный или короткий — последние 8 символов); RPC
     `memory.list|add|update|delete|export`; обработчики ошибок — в `handlers/`;
     `NativeHintsConfig`.
   - ✅ Тесты: адаптер (temp dir, надгробия, битая строка, переписывание, два экземпляра),
     Markdown, сервисы, CLI, RPC.

5. ✅ **Память в промпте и переключатели (Java, CLI, RPC).**
   - ✅ Раздел «Память» в `SystemPromptBuilder` (после правил, вид `memory` в
     `context.usage`), `harness.memory.max-chars`; сборщик получает `PromptContext`
     (режим, `cwd`, флаг памяти).
   - ✅ `harness.memory.enabled`, `--no-memory`; `memoryEnabled` в `SessionState`,
     `session.start {memory}`, `memory.toggle`, `/memory on|off`; строка `settings` в JSONL
     (`SessionSettingsPort`, пишется на первом ходе и при переключении сохранённой сессии),
     восстановление в `ResumeSessionService`.
   - ✅ `session.export {includeMemory}`, `/export --memory`.
   - ✅ Тесты: области, лимит, выключатель и resume; CLI, RPC, JSONL.

6. ✅ **Инструменты памяти и узкий цикл в `chat` (Java).**
   - ✅ `MemoryTools`: `memory_save`, `memory_forget`; в `agent` — при включённой памяти.
   - ✅ `chat`: цикл только с контекстными инструментами при `toolsSupported`; без
     поддержки — стриминг как сейчас. Общий цикл — `ToolLoop`, выбор набора — `TurnTools`.
   - ✅ Уведомление `memory.changed`; в CLI — «Запомнено: …» / «Забыто: …».
   - ✅ Подсказка в разделе «Память»: что сохранять, не хранить секреты.
   - ✅ `NativeHintsConfig`, смоук-тест native.
   - ✅ Тесты: цикл `chat` с фейковой моделью, выключенная память без инструментов, live.

7. ✅ **Skills (Java, CLI, RPC).**
   - ✅ Application: `SkillDescriptor`, `SkillCatalogPort`, `ListSkillsQuery`,
     `LoadSkillQuery`; раздел «Skills» в `SystemPromptBuilder`, `harness.skills.max-chars`.
   - ✅ Infrastructure: `FileSkillCatalogAdapter` (две папки, перекрытие по имени, кеш по
     mtime, разбор frontmatter через Jackson YAML), инструмент `SkillTools.skill(name)` — в
     `agent` и в узком цикле `chat`.
   - ✅ CLI: `/skills`, `/<имя> [аргументы]`, `/skill <имя> [аргументы]`, автодополнение;
     RPC `skills.list`, `turn.send {skill}`.
   - ✅ `NativeHintsConfig`: `SkillTools`, DTO, ресурсы YAML; смоук-тест native.
   - ✅ Тесты: разбор frontmatter (валидный, без `description`, неверное имя), перекрытие,
     чат видит только глобальные, вызов пользователем, инструмент `skill` в обоих режимах.

8. ✅ **Desktop: экспорт сессии в Markdown и PDF.**
   - ✅ Протокол: `PROTOCOL_VERSION = '2'` и проверка версии; типы `session.export`.
   - ✅ Main: `export:markdown` (диалог сохранения), `export:pdf` (скрытое окно с CSP, без
     Node, `printToPDF`: A4, поля, колонтитулы).
   - ✅ Renderer: `print.html`; «Экспорт…» в меню сессии, шапке и палитре `⌘K`, `⌘⇧E`;
     диалог: формат и флажки «Размышления», «Инструменты», «Память».
   - ✅ Тесты: main (мок `printToPDF`), стор, команды; в печатной странице не исполняются
     скрипты из содержимого.

9. ✅ **Desktop: память и переключатели.**
   - ✅ Протокол: `memory.*`, `memoryEnabled`, `memory.changed`.
   - ✅ `Prefs.memoryEnabled` (по умолчанию `true`), нормализация и миграция.
   - ✅ Настройки → «Память»: глобальный switch, записи «Общая» и по проектам, добавить /
     править / удалить, экспорт в Markdown и PDF.
   - ✅ Switch в шапке сессии и на вкладке «Контекст»; плашка «Запомнено / Забыто» в ленте;
     `/remember`, `/forget`, `/memory on|off` в композере.
   - ✅ Тесты: `normalizePrefs`, стор памяти, исполнитель команд.

10. ✅ **Desktop: `INIT.md` и skills.**
    - ✅ Протокол: `project.init`, `skills.list`, `turn.send {skill}`, `instructions`.
    - ✅ Проект: «Инициализировать (INIT.md)» в меню проекта и `/init` в композере; ход
      показывается в ленте как обычный.
    - ✅ Вкладка «Контекст»: действующие файлы правил (размер, обрезка, «Открыть»), разбивка
      окна по разделам.
    - ✅ Skills: автодополнение `/` и палитра `⌘K` с описанием и источником; Настройки →
      «Skills» — список и «Открыть папку»; вызов `skill` в ленте — карточкой «Загружен skill».
    - ✅ Тесты: `lib/slash`, стор, палитра.

11. ✅ **e2e, документация, ручная проверка.**
    - ✅ e2e: `/remember` видна в новой сессии; switch памяти переживает resume; проектная
      запись не видна в чате; экспорт в `.md` и `.pdf`; `/init` создаёт `INIT.md`, правило из
      него попадает в запрос; skill из папки проекта виден в `/` и вызывается.
    - ✅ `docs/desktop.md`, `docs/usage.md`, README: экспорт, память, `INIT.md`, skills;
      сквозная задача `/export` в [implementation-plan.md](implementation-plan.md) — ✅ со
      ссылкой сюда.
    - ✅ Ручная проверка с Ollama: модель сама запоминает факт в чате и использует его в
      новом; `/init` на этом репозитории; skill загружается моделью по описанию; PDF с
      кириллицей, таблицей и кодом.
      Итоги (2026-12-18, `qwen3.5:27b`, временный `HARNESS_HOME`, harness по JSON-RPC, как из
      desktop): в чате модель сама вызвала `memory_save`, новый чат ответил по сохранённому
      факту; на просьбу о сообщении коммита модель сама вызвала `skill(commit-message)` и
      выполнила его инструкции; `/init` на клоне репозитория — 56 вызовов инструментов в
      пределах 25 запросов, ~16 мин, `INIT.md` на 64 строки по фактам репозитория, затем он
      виден в `context.usage`; PDF из печатного окна desktop — кириллица, таблица и
      подсвеченный код на A4. Замечания: заголовки `INIT.md` модель местами копирует из
      промпта вместе с английскими пояснениями, а в «Нельзя» попадает правило самого `/init`;
      на большом репозитории с медленной моделью `/init` идёт долго. ✅ Исправлено в промпте
      (ADR-010, «Команда `/init`»): повторный прогон — 19 вызовов, ~4,5 мин, заголовки
      «Проект» / «Сборка и запуск» / «Структура» / «Соглашения» / «Нельзя» без пояснений, правил
      самого `/init` в файле нет.

## Критерии готовности

- ✅ Любую сессию можно экспортировать в Markdown (CLI и GUI) и PDF (GUI), по желанию — с
  размышлениями, инструментами и памятью.
- ✅ Память включена по умолчанию, выключается глобально и для сессии; состояние сессии
  переживает перезапуск; модель и пользователь управляют записями; проектные записи не видны
  вне проекта; память экспортируется в Markdown и PDF.
- ✅ `/init` создаёт или дополняет `INIT.md`; правила глобального и проектного `INIT.md`
  учитываются в каждом ходе.
- ✅ Skills из `~/.harness/skills` и `.harness/skills` проекта видны модели и пользователю,
  загружаются инструментом `skill` и вызываются `/<имя>`.
- ✅ Все тесты зелёные, native image собирается и проходит смоук-тест.
