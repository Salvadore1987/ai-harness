# Harness

AI-агент для терминала. Работает с локальными моделями Ollama, с Claude API и с другими
API-провайдерами (OpenAI, Gemini, Grok, Kimi, DeepSeek, любой OpenAI-совместимый сервер);
провайдер выбирается прямо в консоли. Написан на Java 25, Spring Boot 4.1 и Spring AI 2.0. Собирается в GraalVM native image и стартует за 0.05–0.15 с.

## Возможности

- **Провайдеры** — Ollama (локально), Claude API и API-провайдеры по шаблонам с ключами в
  зашифрованном хранилище; `/provider` переключает их без перезапуска.
- **Claude Code как движок агента** — установленный `claude` ведёт агентный ход, а инструменты,
  память, skills и `INIT.md` остаются от harness.
- **Чат в терминале** — потоковый вывод, режим размышлений модели, отмена генерации по Ctrl+C.
- **Одиночный запрос** — `-p "вопрос"` печатает ответ в stdout и завершается.
- **Сессии** — каждый диалог сохраняется, его можно продолжить позже.
- **Автоматическое сжатие истории** — когда контекст заполняется, старая часть заменяется
  сводкой.
- **Файлы в запросе** — `@путь` прикладывает файл из рабочей директории.
- **Агент** — в папке проекта модель читает и правит код, выполняет команды и скачивает страницы.
  Что ей можно без вопроса, задаёт [режим](#режимы-агента): `plan`, `manual`, `accept-edits`, `auto`.
- **MCP** — подключение инструментов внешних MCP-серверов.
- **Skills** — переиспользуемые инструкции в формате `SKILL.md` Claude Code: модель загружает
  нужную сама, пользователь вызывает её командой `/<имя>`.
- **База знаний** — поиск по смыслу в ваших папках, файлах и сохранённых разговорах, полностью
  локально; коллекции выгружаются в другие системы (Qdrant, Chroma, pgvector и др.).
- **Агенты** — именованные роли со своими моделью, скиллами, правами и памятью: модель чата
  поручает им задачи, в том числе нескольким сразу, а workflow — свои узлы
  ([docs/usage.md](docs/usage.md#10-агенты)).
- **Workflow** — граф из агентов на разных моделях и решений человека: план на одной модели,
  утверждение, код на другой, проверки параллельно. Порядок задаёт граф, состояние сохраняется
  после каждого узла, упавший запуск продолжается ([docs/usage.md](docs/usage.md#9-workflow-несколько-агентов)).
- **Desktop-приложение** — Harness Desktop на Electron: чаты без проекта, проекты с сессиями
  агента и его файлы в окне, тот же harness внутри.

## Требования

- **GraalVM 25** (Oracle GraalVM или CE) — для сборки бинарника. Для разработки и тестов
  достаточно любого JDK 25.
- **Ollama** с моделью: `ollama pull qwen3.5:27b` — для провайдера `ollama`.
- **Ключ Claude API** в `ANTHROPIC_API_KEY` — для провайдера `anthropic`. Без ключа harness
  работает, но провайдер `anthropic` недоступен.
- **Ключи других API** — по желанию, добавляются `harness providers add` или в desktop.
- **Claude Code CLI** (`claude`) с выполненным `claude /login` или ключом API — для провайдера
  вида «Claude Code».

## Сборка

```bash
./gradlew build                             # компиляция, тесты и проверки качества
./gradlew :harness-bootstrap:nativeCompile  # бинарник: около 70 с и до 7 ГБ памяти
ln -s "$PWD/bin/harness" ~/.local/bin/harness
```

Для разработки можно запускать на JVM без сборки образа:

```bash
./gradlew :harness-bootstrap:bootJar
java --enable-native-access=ALL-UNNAMED -jar harness-bootstrap/build/libs/harness.jar
```

На macOS первый запуск свежесобранного бинарника занимает около 2 с: система проверяет новый
исполняемый файл.

## Запуск

```bash
harness                                              # интерактивный режим (REPL)
harness -p "Объясни, что такое CAP"                  # один запрос, ответ в stdout
harness -p "Объясни, что такое CAP" > cap.md         # ответ в файл, размышления — в консоль
harness -p "Что делает Calc.add?"                    # агент сам читает файлы
harness --mode auto -p "Исправь Calc.add и запусти тесты"  # правки и команды без вопросов
harness --provider anthropic                         # REPL с Claude (нужен ANTHROPIC_API_KEY)
harness list                                         # модели провайдера по умолчанию
harness list --provider anthropic                    # модели Claude
harness ps                                           # модели, загруженные в память Ollama
harness providers                                    # настроенные провайдеры
harness providers add                                # добавить провайдера по шаблону
harness kb                                           # коллекции базы знаний
harness workflow run feature -p "задача"             # workflow из нескольких агентов
harness agents                                       # описанные агенты: общие и этого проекта
```

### Опции

| Опция | Назначение |
|---|---|
| `--provider ollama\|anthropic` | Провайдер новой сессии; по умолчанию `HARNESS_PROVIDER`, при `--resume` — провайдер сессии |
| `--model <тег>` | Модель на старте; по умолчанию — модель по умолчанию провайдера |
| `--cwd <каталог>` | Рабочая директория |
| `--resume [ID]` | Продолжить последнюю сессию директории или указанную |
| `--mode plan\|manual\|accept-edits\|auto` | [Режим агента](#режимы-агента); по умолчанию `manual` |
| `--no-think` | Выключить режим размышлений |
| `--no-memory` | Не подставлять долговременную память в сессиях этого запуска |
| `--no-knowledge` | Не искать в базе знаний в сессиях этого запуска |
| `--verbose` | Статистика токенов и полный вывод инструментов |
| `-p`, `--print <запрос>` | Один запрос без REPL; код выхода 0 или 1 |
| `--help`, `--version` | Справка и версия |

Подкоманды `list [--provider P] [префикс]` и `ps [префикс]` печатают таблицу моделей и
завершаются. `list` отмечает `*` модель по умолчанию провайдера; для недоступного провайдера
завершается с кодом 1. `ps` работает только с Ollama и дополнительно показывает размер, долю GPU,
окно контекста и время до выгрузки.

### Команды REPL

| Команда | Действие |
|---|---|
| `/help` | Список команд |
| `/exit` | Выход (также Ctrl+D или дважды Ctrl+C на пустой строке) |
| `/clear` | Начать новую сессию; текущая сохраняется |
| `/sessions` | Сохранённые сессии этой директории |
| `/resume [id]` | Продолжить сессию; без id — последнюю |
| `/purge` | Удалить сессии этой директории, кроме текущей |
| `/compact` | Сжать историю вручную |
| `/context` | Сколько контекста занято |
| `/save [файл]` | Сохранить последний ответ в файл |
| `/export [файл] [--thinking] [--no-tools] [--memory] [--agents]` | Вся сессия в Markdown |
| `/provider [id]` | Сменить провайдера в новой сессии (Tab дополняет id); без id — список провайдеров |
| `/providers` | Настроенные провайдеры: вид, модель, конец ключа, источник, доступность |
| `/model [имя]` | Сменить модель активного провайдера; без имени — список |
| `/list [префикс]` | Модели активного провайдера; у загруженных в Ollama — PID процесса |
| `/ps [префикс]` | Модели, загруженные в память Ollama (только Ollama) |
| `/stop <имя\|PID>` | Выгрузить модель из памяти Ollama по имени или PID (только Ollama) |
| `/think [on\|off]` | Режим размышлений |
| `/mode [plan\|manual\|accept-edits\|auto]` | [Режим агента](#режимы-агента); без аргумента — текущий |
| `/tools [префикс]` | Инструменты агента |
| `/init` | Модель изучает проект и пишет его правила в `INIT.md` |
| `/init status` | Какие правила `INIT.md` действуют |
| `/init --global` | Путь общего `INIT.md` для всех сессий |
| `/memory` | Долговременная память: общая и этого проекта, затем память агентов |
| `/memory on\|off` | Память в промпте этой сессии: включить или выключить |
| `/memory export [файл]` | Память в Markdown |
| `/remember [--project] <текст>` | Запомнить факт: общий или для этого проекта |
| `/forget <id>` | Забыть запись по `id` из `/memory` |
| `/kb` | База знаний: включена ли она и какие коллекции видит сессия |
| `/kb on\|off` | База знаний в этой сессии: включить или выключить |
| `/kb add\|index\|search\|export\|import\|remove …` | Те же подкоманды, что у `harness kb` ([ниже](#база-знаний)) |
| `/agents` | Агенты: общие и этого проекта |
| `/agents auto on\|off` | Запуск агентов, которых модель выбрала сама, без вопроса в этой сессии |
| `/skills` | Skills: общие и этого проекта |
| `/<skill> [аргументы]` | Вызвать skill; `/skill <имя> [аргументы]` — если имя занято командой |

`@путь` прикладывает файл из рабочей директории, Tab дополняет путь. Многострочный ввод — `\` в
конце строки или Alt+Enter.

## Провайдеры

| Провайдер | Модели | Модель по умолчанию | Что нужно |
|---|---|---|---|
| `ollama` | Установленные в Ollama | `qwen3.5:27b` (`HARNESS_MODEL`) | Запущенная Ollama |
| `anthropic` | Claude из Models API | `claude-opus-5-5` (`HARNESS_ANTHROPIC_MODEL`) | `ANTHROPIC_API_KEY` |

Стартовый провайдер — `--provider` или `HARNESS_PROVIDER` (по умолчанию `ollama`). В REPL
`/provider` показывает провайдеров, их доступность и активного (`*`), а `/provider <имя>`
переключает. Смена провайдера всегда начинает новую сессию с моделью по умолчанию нового
провайдера; история не переносится, предыдущую сессию можно продолжить через `/resume` — она
вернётся к своему провайдеру и модели. `/list`, `/model` и `/context` работают с моделями
активного провайдера.

У Claude размышления включены всегда (adaptive thinking): `/think off` и `--no-think` только
скрывают их текст, глубину задаёт `HARNESS_ANTHROPIC_EFFORT`. Агент с Claude использует
нативный вызов инструментов; режим `text-json` для Claude не поддерживается. Серверные
инструменты Anthropic (web search, code execution) и prompt caching не используются. Почему так
устроено — [ADR-006](docs/adr/ADR-006-runtime-llm-providers.md).

Другие провайдеры добавляются по шаблонам. Шаблон задаёт адрес и модель по умолчанию, так что
обычно достаточно ключа. Определения хранятся в `~/.harness/providers.json`, ключи — в
зашифрованном хранилище ([ADR-011](docs/adr/ADR-011-custom-providers-and-secrets.md)):

| Шаблон | Провайдер | Модель по умолчанию | Ключ |
|---|---|---|---|
| `anthropic` | Claude API | `claude-opus-5-5` | [platform.claude.com](https://platform.claude.com/keys/api-keys) |
| `openai` | OpenAI | `gpt-6.3-astra` | [platform.openai.com](https://platform.openai.com/api-keys) |
| `gemini` | Google Gemini | `gemini-4-carbon` | [aistudio.google.com](https://aistudio.google.com/apikey) |
| `grok` | xAI Grok | `grok-4.7` | [console.x.ai](https://console.x.ai/team/default/api-keys) |
| `kimi` | Moonshot Kimi | `kimi-k3.1-pro` | [platform.kimi.ai](https://platform.kimi.ai/console/api-keys) |
| `deepseek` | DeepSeek | `deepseek-v4-pro` | [platform.deepseek.com](https://platform.deepseek.com/api_keys) |
| `mistral` | Mistral AI | `mistral-large-4-0` | [console.mistral.ai](https://console.mistral.ai/api-keys) |
| `openrouter` | OpenRouter | `anthropic/claude-sonnet-5.5` | [openrouter.ai](https://openrouter.ai/keys) |
| `groq` | Groq | `openai/gpt-oss-120b` | [console.groq.com](https://console.groq.com/keys) |
| `openai-compatible` | Любой OpenAI-совместимый API (vLLM, LM Studio, Ollama `/v1`…) | задаётся | не обязателен |
| `claude-code` | Claude Code CLI как движок агента (ниже) | `fable` | подписка `claude /login` или ключ Claude API |

Все, кроме Claude, работают через Chat Completions. Модели, которые вызывают инструменты только
через Responses API OpenAI, в шаблоны не включены.

Провайдеры настраиваются командами `harness providers`:

```bash
harness providers add                                 # спросит шаблон, id, ключ (ввод без эха)
harness providers add --preset deepseek               # id по умолчанию — имя шаблона
harness providers add work --preset openai-compatible --base-url http://vllm:8000/v1 \
    --model qwen --context qwen=131072 --no-key       # свой сервер без ключа
cat key.txt | harness providers add --preset openai --api-key-stdin
harness providers list                                # id, вид, модель, ключ ••••1234, источник
harness providers edit work --model deepseek-flash    # остальные значения не меняются
harness providers edit work --set-key                 # новый ключ, ввод без эха
harness providers test work                           # список моделей и короткий ответ
harness providers remove work                         # спросит подтверждение; -y — без него
```

Ключ в аргументах не принимается: он попал бы в историю shell и в список процессов. Провайдеров
окружения (`ollama`, `anthropic` из `ANTHROPIC_API_KEY`) команды не меняют; сохранённый
провайдер с тем же id заменяет провайдера окружения. Стартовый провайдер удалить нельзя.

### Claude Code

Провайдер вида `claude-code` отдаёт агентный ход установленному Claude Code CLI: модель и цикл
вызовов ведёт `claude -p`, а инструменты остаются от harness. Встроенные инструменты Claude
Code выключены, MCP-серверы из его настроек не загружаются; harness на каждый процесс `claude`
поднимает MCP-сервер на `127.0.0.1` со своими инструментами (файлы, `run_command`,
`http_fetch`, память, skills, сохранение ответов, MCP-серверы пользователя). Системный промпт
(`INIT.md`, память, skills) и лента событий те же, что с другими провайдерами
([ADR-013](docs/adr/ADR-013-claude-code-agent-engine.md)).

```bash
harness providers add --preset claude-code                   # claude из PATH, вход по подписке
harness providers add --preset claude-code --model sonnet --option effort=high
harness providers edit claude-code --option executable=~/.local/bin/claude
harness providers edit claude-code --option auth=api-key --set-key
harness --provider claude-code
```

| Опция | Значения | Назначение |
|---|---|---|
| `executable` | путь | `claude`; по умолчанию ищется в `PATH`, затем в login shell |
| `auth` | `subscription` (по умолчанию), `api-key` | Вход: подписка `claude /login` или ключ из хранилища harness |
| `effort` | `low` … `max` | `--effort` Claude Code |
| `maxTurns` | число | `--max-turns` хода с инструментами; по умолчанию без предела |

- **Подписка — только для личного использования** владельцем со своим неизменённым `claude`.
  Если harness пользуются другие люди, нужен `auth=api-key`. harness не входит в Claude.ai
  сам: вход выполняет пользователь в `claude /login`.
- Модели — алиасы Claude Code: `fable`, `opus`, `sonnet`, `haiku`, `opus[1m]`, `sonnet[1m]`.
- Один процесс `claude` на сессию; после перезапуска harness или смены модели сессия
  продолжается через `--resume`. `/compact` сжимает историю внутри Claude Code, `/context`
  показывает токены, окно и стоимость из последнего хода. `/ps` и `/stop` к этому провайдеру
  не относятся: модель запускает `claude`.

## Сессии

Сессии хранятся в `~/.harness/sessions/<id>.jsonl` вместе с провайдером и моделью. Когда
история занимает 80 % окна модели, старая часть заменяется сводкой. Окно Ollama читается из
`ollama ps`, окно Claude — из `max_input_tokens` Models API. Последние сообщения, умещающиеся в
четверть окна, остаются дословно.

Последний ответ сохраняется в файл командой `/save [файл]`. Без имени файл называется
`answer-<время>.md`. В папке проекта можно попросить словами: «сохрани этот текст в notes.md».
В обоих случаях текст копируется из истории дословно, модель не генерирует его заново.

Всю сессию выгружает в Markdown команда `/export [файл]`: метаданные, вопросы и ответы, вызовы
инструментов с кратким итогом, отметки компакции. Сжатые сообщения в файл попадают тоже.
`--thinking` добавляет размышления (если они сохраняются: `HARNESS_THINKING_PERSIST=true`),
`--no-tools` убирает вызовы инструментов, `--memory` добавляет в конец раздел «Память» с
записями, которые видит сессия, `--agents` — свёрнутую работу агентов под их вызовами (с
`--no-tools` вызовов нет, и показывать её негде). Без имени файл называется `session-<время>.md`.

## Агент

В папке проекта модель с tool calling работает как агент. Ей доступны инструменты:

| Инструмент | Назначение |
|---|---|
| `read_file`, `list_dir`, `glob`, `grep` | Чтение и поиск по файлам |
| `write_file`, `edit_file` | Создание и правка файлов |
| `run_command` | Выполнение команды в оболочке |
| `http_fetch` | Загрузка веб-страницы |
| `save_answer` | Сохранение последнего ответа в файл |
| `memory_save`, `memory_forget` | Запись и удаление фактов долговременной памяти; только при включённой памяти |
| `skill` | Инструкции skill по имени; только когда сессия видит хотя бы один skill |
| `knowledge_search` | Поиск по базе знаний; только когда она включена и сессия видит включённую коллекцию |
| `present_plan` | План на утверждение; только в режиме `plan` |
| `agent_run` | Задача для описанного агента; только когда сессия видит хотя бы одного без ошибок |
| `agent_create` | Новый агент; всегда после согласия, в любом режиме прав |
| `chat_create` | Новый чат с первым сообщением; только в [Harness Desktop](docs/desktop.md#новый-чат-из-чата) |

Каждый вызов виден в консоли, например `⏺ read_file(src/Main.java)`, с первыми строками
результата. `edit_file` показывает цветной diff.

Как ведёт себя агент:

- Относительные пути считаются от `--cwd`.
- `run_command` запускает `zsh -c` с пустым stdin. По таймауту (120 с) всё дерево процессов
  завершается.
- Ход останавливается после 25 запросов к модели без финального ответа.
- При `-p` с перенаправленным выводом вызовы инструментов идут в stderr, в stdout — только ответ.

### Режимы агента

Режим решает, что агент делает без вопроса. По умолчанию — `manual`.

| Действие | `plan` | `manual` | `accept-edits` | `auto` |
|---|---|---|---|---|
| Чтение файлов, поиск, память | да | да | да | да |
| Правка файлов проекта | отказ | вопрос | да | да |
| Правка вне проекта и `.harness/settings.json` | отказ | вопрос | вопрос | вопрос |
| `http_fetch` | вопрос | вопрос | вопрос | да |
| `run_command` и MCP-инструменты | отказ | вопрос | вопрос | да |
| Опасная команда (`rm -…`, `sudo`, `git push`, …) | отказ | вопрос | вопрос | вопрос |

Режим задают `--mode`, `/mode` и селектор в Harness Desktop. Он живёт в открытой сессии и на диск не
пишется: `--resume` снова начинает с `manual`. `agent`, прежнее название, означает `auto`.

Режим `chat` остался для чатов без проекта (папка `~/.harness/chats`) и для моделей без tool calling.
В проекте с обычной моделью `--mode chat` и `/mode chat` отклоняются.

**Вопрос** показывает команду, аргументы или diff правки:

```text
? Разрешить run_command?
    ./gradlew test
  1 — разрешить · 2 — разрешать всегда: run_command(./gradlew test) · 3 [причина] — отклонить
Ответ:
```

- Причину отказа получает модель: `3 сначала прочитай README`.
- Время на ответ не ограничено, у провайдера Claude Code — один час. Ctrl+C отменяет весь ход.
- Если терминала нет, например `-p` в скрипте, вызов с вопросом отклоняется, и модель узнаёт причину.
  Для таких запусков нужны правила `allow` или `--mode auto`.

**План.** В `plan` модель изучает проект и показывает план. Варианты: выполнять с вопросами (`manual`),
выполнять с правками без вопросов (`accept-edits`) или доработать с комментарием. Выбранный режим
остаётся и в сессии.

**Правила проекта** лежат в `<проект>/.harness/settings.json`. Ответ «разрешать всегда» дописывает туда
точную команду или имя инструмента, остальное можно добавить вручную:

```json
{ "permissions": {
    "allow": ["run_command(./gradlew test*)", "http_fetch"],
    "ask":   ["run_command(docker *)"] } }
```

- Запись — имя инструмента или `run_command(шаблон)`, `*` означает любой текст.
- `allow` снимает вопрос, но не действует на опасные команды, запись вне проекта, сам `settings.json`,
  отказы режима `plan` и составные команды (с `;`, `&`, `|`, `>` и подобными).
- `ask` добавляет команды к встроенному списку опасных; сократить этот список файл не может.

**Это не песочница.** Список опасных команд защищает от ошибок модели, но скрипт его обходит. Читать
модель может и файлы вне проекта, без вопроса. Чужой репозиторий может принести свой `allow`:
просмотрите `.harness/settings.json`, прежде чем запускать в нём агента. Подробности —
[ADR-015](docs/adr/ADR-015-permission-modes.md).

### Модели без tool calling

Такие модели работают через текстовый протокол. Инструменты описываются в системном промпте,
модель пишет вызов блоком ```` ```tool ```` в конце ответа, а harness прячет его из вывода.
Режим выбирается по префиксу имени модели в `~/.harness/config.yml`. Ключи с точкой
записываются в квадратных скобках:

```yaml
harness:
  tool-call-modes:
    "[codellama]": text-json
    "[qwen3.5]": native
  default-tool-call-mode: native
```

## Правила INIT.md

Правила для модели пишутся в Markdown, как `CLAUDE.md`:

- `~/.harness/INIT.md` действует во всех сессиях и чатах;
- `INIT.md` в папке проекта — в сессиях этого проекта.

Сначала идут общие правила, затем правила проекта. Harness подставляет их в системное
сообщение каждого хода, в проектах и в чатах. В историю сессии они не попадают, поэтому
правка файла действует со следующего хода. Родительские папки не просматриваются. Вместе
файлы ограничены `HARNESS_INSTRUCTIONS_MAX_CHARS` символами: сверх лимита текст обрезается, и
модель видит пометку об этом. `/init status` показывает действующие файлы и их размер,
`/context` — сколько токенов занимают системный промпт, правила, память и история.

`/init` в папке проекта создаёт `INIT.md` за вас. Модель изучает проект в агентном ходе и
записывает разделы «Проект», «Сборка и запуск», «Структура», «Соглашения» и «Нельзя». Ход
идёт в режиме сессии (из `plan` — в `manual`), поэтому `manual` спросит перед записью файла. Если файл
уже есть, модель дополняет его и не удаляет ваши правила. Модель без tool calling ничего
не изучает: `/init` создаёт шаблон с пустыми разделами, а существующий файл не трогает. В
чате `/init` недоступен, общий файл правится вручную (`/init --global` покажет путь).
В Harness Desktop — пункт «Инициализировать (INIT.md)» в меню проекта, действующие файлы — на
вкладке «Контекст» ([docs/desktop.md](docs/desktop.md#правила-initmd)).

## Долговременная память

Короткие факты, которые сохраняются между сессиями:

- общие видны во всех чатах и сессиях — например, язык или стиль ответов;
- проектные видны только сессиям своего проекта — например, как запускать тесты.

Записи хранятся в `~/.harness/memory.jsonl`, в папку проекта harness не пишет.

```text
/remember Отвечай по-русски и кратко
/remember --project Тесты: ./gradlew test
/memory                      # список с короткими id
/forget 1a2b3c4d             # удалить по id из списка
/memory export memory.md     # в Markdown
```

Память, которую видит сессия, каждый ход попадает в системный промпт после правил `INIT.md`:
правка через `/remember` или `/forget` действует со следующего хода. Правила `INIT.md` важнее
памяти. Раздел ограничен `HARNESS_MEMORY_MAX_CHARS` символами. Если записи не помещаются, до
половины места получают близкие по смыслу к вопросу, остальное — самые свежие, а модель видит,
сколько пропущено. Для сравнения по смыслу нужна модель эмбеддингов, та же, что у
[базы знаний](#база-знаний); без неё и с Claude Code остаются только самые свежие.

Память включена по умолчанию (`HARNESS_MEMORY_ENABLED`). `--no-memory` выключает её на запуск,
`/memory off` — в текущей сессии; записи при этом сохраняются. Флаг хранится в файле сессии,
и `--resume` его восстанавливает. `/memory` показывает, включена ли память.

Модель тоже пишет память — инструментами `memory_save` и `memory_forget`: когда вы просите
что-то запомнить или называете устойчивое предпочтение. Каждое изменение видно в выводе:
`◆ Запомнено (общая): 1a2b3c4d  …` или `◆ Забыто: …`, и его можно отменить через `/forget`.
Секреты модель сохранять не должна, об этом сказано в промпте. Инструменты работают и в
режиме `chat`: если модель умеет tool calling, ход чата идёт с одними инструментами памяти,
к файлам и командам у неё доступа нет. Без tool calling или при выключенной памяти чат
отвечает как раньше, память только читается.

Запись — до 1000 символов. В чате проектной памяти нет, `--project` там не работает. Через
desktop-протокол память доступна методами `memory.list`, `memory.add`, `memory.update`,
`memory.delete`, `memory.export` и `memory.toggle`; `session.start {memory}` задаёт флаг новой
сессии и значение по умолчанию для следующих, `SessionState.memoryEnabled` возвращает текущий.
В Harness Desktop память правится в настройках, раздел «Память»
([docs/desktop.md](docs/desktop.md#память)). Изменения, которые делает модель,
приходят уведомлением `memory.changed {entry, action}`.

## База знаний

Коллекции папок, файлов и сохранённых разговоров, в которых модель ищет по смыслу и ссылается на
источники. Векторы считает Ollama, всё хранится в `~/.harness/knowledge`. Один раз скачайте модель
эмбеддингов:

```bash
ollama pull qwen3-embedding:0.6b
harness kb add docs ~/projects/my-app/docs   # создать коллекцию или добавить источники
harness kb index docs                        # новые и изменённые файлы
harness kb search "как выпустить релиз"      # проверить поиск
harness -p "Как выпустить релиз?"            # модель ищет сама
```

| Команда | Действие |
|---|---|
| `harness kb` | Список коллекций |
| `kb add [--project] <имя> <путь>…` | Создать коллекцию или добавить источники; `--project` — только для сессий этого проекта |
| `kb index <имя>` | Проиндексировать изменения; Ctrl+C останавливает после текущего документа |
| `kb search <запрос>` | Ближайшие фрагменты включённых коллекций |
| `kb export <имя> [файл] [--format jsonl] [--no-vectors]` | Выгрузить коллекцию; файл содержит текст документов |
| `kb import <файл>` | Создать коллекцию из архива; занятое имя получает номер |
| `kb remove <имя> [-y]` | Удалить коллекцию и индекс, документы остаются |

В REPL те же команды — `/kb …`. Автоматического слежения за файлами нет: после правок запустите
`kb index` ещё раз, неизменённые файлы он пропустит.

Модель с tool calling вызывает `knowledge_search` в проектах и в чатах, в выводе видна строка
`◆ База знаний: фрагментов — 5 (docs)`. Модели без tool calling harness сам подставляет найденные
фрагменты в промпт (до `HARNESS_KNOWLEDGE_MAX_CHARS` символов). `/kb off` выключает базу знаний в
сессии, `--no-knowledge` — на запуск. В чате через Claude Code база знаний недоступна, в проекте —
работает.

Индексируются текстовые файлы и код до 1 МБ. Пропускаются бинарные файлы, `.git`, `node_modules`,
`build`, `dist`, `target`, всё из `.gitignore` и `.harnessignore`, а также похожее на секреты:
`.env*`, ключи, `*credentials*`. PDF и DOCX не поддерживаются.

Векторы разных моделей несравнимы: после смены `HARNESS_KNOWLEDGE_EMBEDDING_MODEL` выполните
`kb index` для каждой коллекции. Загрузка выгрузки в Qdrant, Chroma, pgvector, LangChain и
LlamaIndex — в [docs/knowledge-export.md](docs/knowledge-export.md), решения — в
[ADR-012](docs/adr/ADR-012-knowledge-base-rag.md).

## Skills

Skill — папка с файлом `SKILL.md`: YAML-frontmatter с `name` и `description`, дальше
инструкции. Рядом можно положить шаблоны, примеры и скрипты. Формат тот же, что у Claude Code,
готовые skills копируются без правок.

```markdown
---
name: commit-message
description: Пишет сообщение коммита в формате Conventional Commits. Используй, когда просят сообщение коммита.
---
1. Прочитай diff.
2. Тип и область — по изменённым модулям, тема — в повелительном наклонении.
```

| Папка | Кто видит |
|---|---|
| `~/.harness/skills/<имя>/SKILL.md` | Все сессии и чаты |
| `<проект>/.harness/skills/<имя>/SKILL.md` | Сессии проекта; перекрывает общий skill с тем же именем |

- `name` — латиница в нижнем регистре, цифры и `-`, до 64 символов; `description` обязательно,
  до 1024 символов. Остальные поля frontmatter (`allowed-tools` и др.) игнорируются. Skill с
  ошибкой пропускается, причина пишется в `~/.harness/logs/harness.log`.
- Модель видит только список «имя — описание» (не больше `HARNESS_SKILLS_MAX_CHARS` символов) и
  загружает нужный skill инструментом `skill`. Файлы папки она читает `read_file` в сессии
  проекта. Новый или изменённый skill действует со следующего хода, без перезапуска.
- В чате skills тоже работают, если модель умеет tool calling: ход идёт с инструментами
  `skill` и памяти, к файлам доступа нет. В чате видны только общие skills.
- `/skills` — список, `/<имя> [аргументы]` — вызвать skill самому: инструкции идут в ход вслед
  за вашим текстом. Встроенные команды важнее одноимённых skills, для них — `/skill <имя>`.
- Desktop-протокол: `skills.list {cwd?}` и `turn.send {text, skill}`. В Harness Desktop skills
  есть в меню `/`, палитре `⌘K` и в настройках, раздел «Навыки»
  ([docs/desktop.md](docs/desktop.md#skills)).

Skill — только текст, сам он ничего не выполняет. Скрипты из его папки агент запускает через
`run_command`, как любые команды. Skills и `INIT.md` из чужого репозитория — инструкции его
автора для модели: просмотрите их, прежде чем запускать агента.

## MCP

Инструменты внешних MCP-серверов доступны агенту под именами `mcp__<сервер>__<инструмент>`.
В `/tools` имя сервера показано во второй колонке.

stdio-серверы описываются в `~/.harness/mcp.json` в формате Claude Desktop:

```json
{
  "mcpServers": {
    "filesystem": {
      "command": "npx",
      "args": ["-y", "@modelcontextprotocol/server-filesystem", "/Users/me/proj"]
    }
  }
}
```

Streamable HTTP-серверы и их заголовки задаются в `~/.harness/config.yml`. Значения заголовков
лучше брать из переменных окружения; пустой заголовок не отправляется:

```yaml
spring:
  ai:
    mcp:
      client:
        streamable-http:
          connections:
            remote: { url: https://mcp.example.com, endpoint: /mcp }
harness:
  mcp:
    headers:
      remote:
        Authorization: "Bearer ${REMOTE_MCP_TOKEN:}"
```

Серверы подключаются в фоне после запуска, REPL их не ждёт. Первый агентный ход или `/tools`
дожидается подключения. Недоступный сервер пропускается с предупреждением
`⚠ MCP-сервер «…» недоступен: …`, остальные инструменты продолжают работать. Список
инструментов фиксируется на всю сессию.

## Конфигурация

Значения задаются переменными окружения или в `~/.harness/config.yml`.

| Переменная | По умолчанию | Назначение |
|---|---|---|
| `HARNESS_PROVIDER` | `ollama` | Провайдер на старте: `ollama`, `anthropic` или id добавленного провайдера |
| `HARNESS_MODEL` | `qwen3.5:27b` | Модель Ollama по умолчанию |
| `HARNESS_OLLAMA_BASE_URL` | `http://localhost:11434` | Адрес Ollama |
| `HARNESS_NUM_CTX` | `65536` | Окно контекста Ollama; применяется при загрузке модели |
| `HARNESS_COMPACT_THRESHOLD` | `0.8` | Доля окна, при которой история сжимается |
| `HARNESS_KEEP_TAIL_SHARE` | `0.25` | Доля окна под сообщения, которые остаются дословно |
| `HARNESS_CHARS_PER_TOKEN` | `3.5` | Символов на токен для оценки |
| `HARNESS_KEEP_ALIVE` | `30m` | Сколько Ollama держит модель в памяти |
| `HARNESS_TEMPERATURE` | `0.2` | Температура Ollama |
| `HARNESS_THINKING_ENABLED` | `true` | Режим размышлений на старте |
| `HARNESS_THINKING_DISPLAY` | `stream` | `stream` — текст рассуждений, `summary` — одна строка |
| `HARNESS_THINKING_PERSIST` | `false` | Писать рассуждения в файл сессии |
| `HARNESS_AGENT_MAX_ITERATIONS` | `25` | Запросов к модели в одном агентном ходе |
| `HARNESS_AGENT_MAX_PARSE_FAILURES` | `2` | Нечитаемых вызовов подряд до остановки |
| `HARNESS_AGENT_MAX_PARALLEL` | `4` | Агентов, которые работают одновременно в одном ходе, от 1 до 16 |
| `HARNESS_AGENT_MAX_DEPTH` | `3` | Уровней вложенности агентов, от 1 до 5; 1 — агенты не вызывают других агентов |
| `HARNESS_AGENT_AUTOSTART` | `false` | Запускать без вопроса агентов, которых модель выбрала сама, в новых сессиях |
| `HARNESS_TOOLS_MAX_OUTPUT_CHARS` | `8000` | Предел вывода инструмента для модели |
| `HARNESS_INSTRUCTIONS_MAX_CHARS` | `8000` | Символов из `INIT.md` (общего и проекта вместе) в системном промпте |
| `HARNESS_MEMORY_ENABLED` | `true` | Подставлять долговременную память в новые сессии |
| `HARNESS_MEMORY_MAX_CHARS` | `4000` | Символов записей памяти в системном промпте |
| `HARNESS_KNOWLEDGE_ENABLED` | `true` | Искать в базе знаний в новых сессиях |
| `HARNESS_KNOWLEDGE_MAX_CHARS` | `4000` | Символов найденных фрагментов в промпте модели без tool calling |
| `HARNESS_KNOWLEDGE_EMBEDDING_MODEL` | `qwen3-embedding:0.6b` | Модель эмбеддингов в Ollama; после смены нужна переиндексация |
| `HARNESS_KNOWLEDGE_BATCH_SIZE` | `32` | Фрагментов в одном запросе эмбеддингов |
| `HARNESS_KNOWLEDGE_DOCUMENT_PREFIX` | — | Текст перед каждым документом, например `search_document: ` для `nomic-embed-text` |
| `HARNESS_KNOWLEDGE_QUERY_INSTRUCTION` | — | Текст перед каждым запросом |
| `HARNESS_KNOWLEDGE_MAX_FILE_BYTES` | `1048576` | Файлы больше не индексируются |
| `HARNESS_SKILLS_MAX_CHARS` | `4000` | Символов списка skills в системном промпте |
| `HARNESS_TOOLS_SHELL` | `/bin/zsh` | Оболочка для `run_command` |
| `HARNESS_TOOLS_COMMAND_TIMEOUT` | `120s` | Таймаут `run_command` |
| `HARNESS_TOOLS_HTTP_TIMEOUT` | `30s` | Таймаут `http_fetch` |
| `HARNESS_DEFAULT_TOOL_CALL_MODE` | `native` | Режим вызова инструментов Ollama по умолчанию |
| `HARNESS_MCP_REQUEST_TIMEOUT` | `30s` | Таймаут запроса к MCP-серверу |
| `ANTHROPIC_API_KEY` | — | Ключ Claude API; без него провайдер `anthropic` недоступен |
| `ANTHROPIC_BASE_URL` | `https://api.anthropic.com` | Адрес Claude API |
| `HARNESS_ANTHROPIC_MODEL` | `claude-opus-5-5` | Модель Claude по умолчанию |
| `HARNESS_ANTHROPIC_MAX_TOKENS` | `64000` | Предел токенов ответа Claude (1–128000) |
| `HARNESS_ANTHROPIC_EFFORT` | `high` | Глубина размышлений Claude: `low`, `medium`, `high`, `xhigh`, `max` |
| `HARNESS_ANTHROPIC_FALLBACK_CONTEXT_LENGTH` | `HARNESS_NUM_CTX` | Окно Claude, если Models API не сообщил `max_input_tokens` |
| `HARNESS_OPENAI_MAX_TOKENS` | `0` | Предел токенов ответа OpenAI-совместимых провайдеров; `0` — предел модели |
| `HARNESS_OPENAI_REASONING_EFFORT` | `medium` | `reasoning_effort` для моделей, отмеченных как reasoning: `low`, `medium`, `high` |
| `HARNESS_OPENAI_FALLBACK_CONTEXT_LENGTH` | `HARNESS_NUM_CTX` | Окно модели, о которой не сообщают ни `/models`, ни настройки провайдера |
| `HARNESS_CLAUDE_CODE_STARTUP_TIMEOUT` | `30s` | Сколько ждать подключения MCP-сервера harness к `claude` |
| `HARNESS_CLAUDE_CODE_COMMAND_TIMEOUT` | `10s` | Таймаут `claude --version` и поиска `claude` в login shell |
| `HARNESS_CLAUDE_CODE_RECHECK_AFTER` | `30s` | Через сколько снова искать ненайденный `claude` |
| `HARNESS_CLAUDE_CODE_FALLBACK_CONTEXT_LENGTH` | `200000` | Окно модели Claude Code до первого хода |
| `HARNESS_MASTER_KEY_STORE` | `auto` | Где мастер-ключ хранилища ключей: `keychain` — Keychain macOS, `file` — `~/.harness/vault.key`, `auto` — Keychain, если он есть, иначе файл |
| `HARNESS_HOME` | `~/.harness` | Сессии, история ввода, логи, `config.yml`, `mcp.json`, `providers.json`, `vault.json` |

Логи пишутся только в `~/.harness/logs/harness.log`: консоль занята диалогом. API-ключи не
попадают ни в логи, ни в сообщения об ошибках, ни в ответы протокола desktop.

## Тесты

```bash
./gradlew test                                         # unit, WireMock и ArchUnit, без Ollama и Claude API
./gradlew test -PincludeTags=live                      # против локальной Ollama с qwen3.5:27b
./gradlew :harness-adapter:anthropic:test -PincludeTags=live  # против Claude API, нужен ANTHROPIC_API_KEY
./gradlew :harness-adapter:openai:test -PincludeTags=live-openai  # OPENAI_API_KEY, OPENAI_BASE_URL, HARNESS_OPENAI_MODEL
./gradlew :harness-bootstrap:test -PincludeTags=live-claude-code  # сценарий на установленном claude
./gradlew :harness-bootstrap:test -PincludeTags=native # собирает образ и проверяет бинарник
```

## Модули

| Модуль | Содержимое |
|---|---|
| `harness-application` | Ядро без фреймворков: модели, порты, use case'ы, мапперы |
| `harness-infrastructure` | Адаптеры: CLI, консоль, хранение сессий, инструменты, MCP-клиент, маршрутизация провайдеров |
| `harness-adapter:ollama` | Провайдер Ollama (Spring AI) |
| `harness-adapter:anthropic` | Провайдер Claude (Anthropic Java SDK) |
| `harness-adapter:openai` | OpenAI-совместимые провайдеры: OpenAI, Gemini, Grok, Kimi, DeepSeek, vLLM и др. (OpenAI Java SDK) |
| `harness-adapter:claudecode` | Claude Code CLI как движок агента: процесс `claude`, stream-json, сессии |
| `harness-bootstrap` | Точка входа, конфигурация Spring, сборка `bootJar` и native image |

## Desktop-приложение

Harness Desktop — графический клиент: сайдбар с чатами и проектами, чат со стримингом,
размышлениями и карточками инструментов, правая панель с файлами сессии, контекстом и
MCP-серверами, экспорт сессии в Markdown и PDF, память и база знаний с переключателями, правила `INIT.md`
и `/init`, skills в меню `/` и палитре, вкладка «Провайдеры» для API-ключей, экран «Сценарии» с
редактором графа и просмотром запусков. Чат начинается сразу после запуска, без папки, и всегда идёт в режиме `chat`;
сессия проекта начинается в режиме `manual`: перед правкой или командой появляется карточка с вопросом. Приложение запускает `harness serve --stdio` дочерним процессом и общается с
ним по JSON-RPC; логика остаётся в Java.

```bash
./gradlew :harness-bootstrap:nativeCompile
cd harness-desktop && npm install
npm run dev    # запуск из исходников
npm run dist   # dmg с бинарником harness внутри: harness-desktop/dist
```

Установка, горячие клавиши, настройки, e2e-тесты и сборка — в [docs/desktop.md](docs/desktop.md).

## Документация

- [Сборка](docs/build.md)
- [Запуск бинарника](docs/run.md)
- [Использование](docs/usage.md)
- [Desktop-приложение](docs/desktop.md)
- [Выгрузка базы знаний в другие системы](docs/knowledge-export.md)
- [Руководства в PDF](docs/manuals/README.md): Harness Desktop и CLI (INIT.md, память, база знаний, skills, MCP, workflow, агенты)
- [Агенты](docs/agents.md): спецификация, [план](docs/agents-plan.md) и [ADR-016](docs/adr/ADR-016-agents.md)
- [Редизайн CLI](docs/cli-design-plan.md): план и [ADR-018](docs/adr/ADR-018-terminal-interface.md)
- [Мультиагентные workflow](docs/multi-agent-workflows/README.md): спецификация, план и ADR-014
- [Файлы разных форматов](docs/file-attachments/README.md): спецификация вложений PDF, картинок и документов Office (не реализовано)
