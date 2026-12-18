# ADR-009. Экспорт сессии и памяти: Markdown в harness, PDF в desktop

- **Статус:** принято
- **Дата:** 2026-12-18
- **Контекст:** ADR-002, ADR-004, ADR-007, ADR-008,
  [assistant-context-plan.md](../assistant-context-plan.md), запрос «export в markdown, pdf;
  memory тоже должна экспортироваться»

## Контекст

`/save` и `save_answer` (ADR-004) сохраняют один ответ. Выгрузить сессию целиком нельзя:
ADR-004 оставил `/export` как возможное расширение, в
[implementation-plan.md](../implementation-plan.md) он числится в сквозных задачах.

Нужно:

- экспорт чата и сессии проекта в Markdown — в CLI и в GUI;
- экспорт в PDF — как минимум в GUI;
- экспорт долговременной памяти (ADR-008) — отдельно и разделом экспорта сессии.

Ограничения: native image (ADR-002) — каждая библиотека с reflection и ресурсами требует
hints и проверки; ответы на русском языке, с таблицами GFM и блоками кода.

## Решения

### 1. Markdown собирает harness

`ExportSessionUseCase` (`ExportSessionService`) читает историю через `ConversationPort`,
метаданные — через `SessionCatalogPort` и строит `SessionTranscript` — модель документа
без форматирования. Текст из неё делает выходной порт `TranscriptRendererPort`, адаптер
`MarkdownTranscriptAdapter` (`out/export`). Файл пишет `AnswerFilePort` из ADR-004.

Точки входа:

| Где | Как |
|---|---|
| CLI | `/export [файл] [--thinking] [--no-tools] [--memory]` |
| RPC | `session.export {sessionId?, path?, includeThinking?, includeTools?, includeMemory?}` → `{markdown, path \| null}` |

Без `path` RPC файл не пишет и возвращает только текст: так desktop сам выбирает место
через диалог сохранения и строит из того же текста PDF. Без `sessionId` экспортируется
активная сессия. В CLI без имени файл называется `session-<yyyyMMdd>-<HHmmss>.md` по
локальному времени, путь считается от `--cwd`, как в ADR-004.

### 2. Состав документа

```markdown
# <заголовок сессии>

| | |
|---|---|
| Провайдер / модель | OLLAMA / qwen3.5:27b |
| Папка | /Users/me/app |
| Начата / экспорт | 2026-12-18 10:02 / 2026-12-18 11:40 |

## Пользователь
…
## Ассистент
…
> Инструменты: `read_file` build.gradle.kts → 120 строк; `run_command` ./gradlew test → exit 0
```

- По умолчанию: сообщения пользователя и ответы ассистента; вызовы инструментов — одной
  цитатой на ход (имя, главный аргумент, краткий итог), без полного вывода.
- `includeThinking` — размышления блоком `<details>` перед ответом.
- `includeTools=false` — без вызовов инструментов.
- Компакция — отметка «Ранние сообщения сжаты» и текст сводки.
- `includeMemory` — раздел «Память» в конце: записи, которые сессия видит сейчас (общие и
  проектные).
- Системные сообщения не выводятся: промпт собирается заново каждый ход (ADR-010).

### 3. Экспорт памяти

`ExportMemoryQuery` + `MarkdownMemoryAdapter`: разделы «Общая» и по одному на проект, в
каждом — записи с датой изменения. Точки входа: `/memory export [файл]` и
`memory.export {cwd?, path?}`. Без `cwd` экспортируется вся память, с `cwd` — общая и память
этого проекта.

### 4. PDF делает desktop

Main-процесс Electron получает Markdown от `session.export` или `memory.export` и:

1. открывает скрытый `BrowserWindow` с печатной страницей `print.html` — без Node, с той же
   CSP, что у основного окна;
2. рендерит Markdown тем же `react-markdown` + `remark-gfm` и подсветкой, что в чате, в
   светлой теме с печатным CSS (поля, разрывы страниц не внутри блоков кода и таблиц);
3. вызывает `webContents.printToPDF` (A4, колонтитулы: заголовок, номер страницы) и пишет
   файл, выбранный в диалоге сохранения.

Содержимое сессии — данные модели и пользователя. `react-markdown` не исполняет HTML из
Markdown, CSP запрещает скрипты, поэтому печатная страница не исполняет ничего из сессии.

### 5. PDF в CLI не делается

`/export` пишет только `.md`. Конвертация — внешними средствами (`pandoc session.md -o
session.pdf`), это описано в `docs/usage.md`.

## Рассмотренные альтернативы

| Вариант | Почему нет |
|---|---|
| PDF в Java (OpenPDF, Flying Saucer, PDFBox) | Hints для native image, встраивание шрифтов с кириллицей, отдельный рендер Markdown → HTML → PDF, который отличался бы от вида в чате |
| Markdown в desktop из `session.history` | Разбор истории и формат документа повторяются в TypeScript; CLI и GUI давали бы разные файлы |
| Вызов `pandoc` или Chrome из harness | Внешняя зависимость, которой у пользователя может не быть |
| Экспорт в HTML | Не просили; HTML получается из того же Markdown, если понадобится |
| Сохранять вызовы инструментов целиком | Документ раздувается выводом команд и содержимым файлов; полная история и так есть в JSONL |

## Последствия

- Закрыта сквозная задача `/export` из implementation-plan.md; `/record` и `--output` из
  ADR-004 остаются отдельной задачей.
- Новые сценарии `ExportSessionUseCase` и `ExportMemoryQuery`, порт
  `TranscriptRendererPort`, адаптеры Markdown, RPC `session.export` и `memory.export`.
- Desktop: печатная страница, IPC `export:markdown` и `export:pdf`, диалог экспорта.
- Вид PDF зависит от версии Chromium в Electron: при обновлении Electron проверяется e2e
  экспорта.
