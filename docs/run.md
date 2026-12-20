# Запуск скомпилированной версии

Как запускать уже собранный бинарник `harness`. Как его собрать — в [build.md](build.md),
работа с REPL, агентом и сессиями — в [usage.md](usage.md).

## Что нужно для запуска

- Бинарник `harness` — macOS на Apple Silicon (arm64). Это самостоятельный исполняемый файл:
  **JDK и GraalVM для запуска не нужны.**
- Хотя бы один провайдер:
  - запущенная [Ollama](https://ollama.com) с моделью:

    ```bash
    ollama pull qwen3.5:27b
    ```

  - ключ Claude API в `ANTHROPIC_API_KEY` — для провайдера `anthropic`;
  - установленный [Claude Code](https://claude.com/claude-code) (`claude`) с выполненным
    `claude /login` или ключом API — для провайдера `claude-code`
    ([usage.md](usage.md#claude-code)).

## Где лежит бинарник

После сборки — `harness-bootstrap/build/native/nativeCompile/harness`. Запускать можно
напрямую или через скрипт `bin/harness` из репозитория:

```bash
bin/harness --version
```

Скрипт ищет бинарник по пути выше; другой путь задаётся переменной `HARNESS_BINARY`:

```bash
HARNESS_BINARY=/opt/harness/harness bin/harness
```

## Установка в PATH

Вариант 1 — ссылка на скрипт в репозитории (после пересборки подхватится новый бинарник):

```bash
ln -s "$PWD/bin/harness" ~/.local/bin/harness
```

Вариант 2 — скопировать бинарник, тогда репозиторий для запуска не нужен:

```bash
cp harness-bootstrap/build/native/nativeCompile/harness ~/.local/bin/harness
```

Убедитесь, что `~/.local/bin` есть в `PATH`, и проверьте:

```bash
harness --version   # harness 0.1.0
```

### Перенос на другой Mac

Скопируйте один файл `harness` — других файлов не требуется. Если macOS блокирует запуск
скачанного файла, снимите атрибут карантина:

```bash
xattr -d com.apple.quarantine ~/.local/bin/harness
```

Первый запуск нового бинарника занимает около 2 с — система проверяет файл; дальше старт
0.05–0.15 с.

## Запуск

Harness работает с каталогом, из которого запущен (или указанным в `--cwd`):

```bash
cd ~/projects/my-app
harness                                   # интерактивный REPL
harness -p "Объясни, что такое CAP"       # один запрос: ответ в stdout, код выхода 0/1
harness --mode auto                       # агент правит файлы и запускает команды без вопросов
harness --resume                          # продолжить последнюю сессию этого каталога
harness --provider anthropic              # REPL с Claude (нужен ANTHROPIC_API_KEY)
harness list                              # модели провайдера по умолчанию и их возможности
harness list --provider anthropic         # модели Claude
harness ps                                # модели в памяти Ollama: размер, GPU, контекст, выгрузка
```

`harness providers list|add|edit|remove|test` настраивает другие API — OpenAI, Gemini, Grok,
Kimi, DeepSeek и любой OpenAI-совместимый сервер ([usage.md](usage.md#свои-провайдеры)).

`harness kb list|add|index|search|export|import|remove` ведёт базу знаний
([README](../README.md#база-знаний)); коллекции проекта берутся из текущей папки или `kb --cwd`.
Код выхода — 0, при ошибке и остановке по Ctrl+C — 1. Нужна модель эмбеддингов:
`ollama pull qwen3-embedding:0.6b`.

Подкоманды `list` и `ps` печатают таблицу и сразу выходят (код 0, при ошибке 1), сессию не
открывают. Обе принимают префикс имени: `harness list qwen`. `list --provider P` показывает
модели указанного провайдера, для недоступного — код 1; `ps` работает только с Ollama.

```text
$ harness ps
МОДЕЛЬ                             РАЗМЕР ПРОЦЕССОР      КОНТЕКСТ  ВЫГРУЗКА
qwen3.5:27b                         20 GB 100% GPU          32768  через 9 мин
```

| Опция | Назначение |
|---|---|
| `--provider <id>` | Провайдер новой сессии: `ollama`, `anthropic` или добавленный `harness providers add`; по умолчанию `HARNESS_PROVIDER` (`ollama`); `--resume` продолжает провайдера сессии |
| `--model <тег>` | Модель вместо модели по умолчанию провайдера (`qwen3.5:27b` у Ollama, `claude-opus-5-5` у Claude) |
| `--cwd <каталог>` | Рабочая директория вместо текущей |
| `--mode plan\|manual\|accept-edits\|auto` | Режим агента на старте, по умолчанию `manual`: перед каждым изменением вопрос ([README](../README.md#режимы-агента)) |
| `--resume [ID]` | Продолжить последнюю сессию каталога или указанную |
| `--no-think` | Начать с выключенным режимом размышлений |
| `--no-memory` | Не подставлять долговременную память в промпт |
| `--no-knowledge` | Не искать в базе знаний |
| `--verbose` | Статистика токенов и полный вывод инструментов |
| `-p`, `--print <запрос>` | Один запрос без REPL |
| `-h`, `--help` / `-V`, `--version` | Справка и версия |

Что делать дальше в REPL — в [usage.md](usage.md).

## Настройка без пересборки

Бинарник читает настройки при каждом запуске, пересобирать его не нужно:

1. Переменные окружения `HARNESS_*` — полная таблица в
   [README](../README.md#конфигурация).
2. Файл `~/.harness/config.yml` — те же свойства в YAML.
3. `~/.harness/mcp.json` — stdio MCP-серверы.

```bash
HARNESS_OLLAMA_BASE_URL=http://gpu-box:11434 harness   # Ollama на другой машине
HARNESS_MODEL=qwen3.5:27b HARNESS_NUM_CTX=32768 harness
ANTHROPIC_API_KEY=sk-ant-... HARNESS_PROVIDER=anthropic harness
```

```yaml
# ~/.harness/config.yml
harness:
  provider: ollama          # или anthropic — нужен ANTHROPIC_API_KEY
  model: qwen3.5:27b
  thinking:
    display: summary
  anthropic:
    model: claude-opus-5-5
    effort: high
  claude-code:
    startup-timeout: 60s    # медленный старт claude и его MCP-подключения
```

Ключ Claude API лучше держать в переменной окружения `ANTHROPIC_API_KEY` или добавить командой
`harness providers add --preset anthropic`, но не в `config.yml`. Ключи добавленных
провайдеров шифруются; мастер-ключ — в Keychain macOS, а с `HARNESS_MASTER_KEY_STORE=file`
(сервер, контейнер, CI) — в `~/.harness/vault.key`.

Ограничение native image: включение и выключение компонентов (`@ConditionalOnProperty`,
например `harness.cli.enabled` или `spring.ai.mcp.client.enabled`) зафиксировано при сборке
и из `config.yml` не меняется. Адреса, таймауты, модели, MCP-подключения и заголовки
меняются как обычно. Все виды провайдеров, включая Claude Code, всегда собраны в бинарник, активный выбирается при
запуске и командой `/provider` — пересборка для этого не нужна.

## Файлы на диске

Всё хранится в `~/.harness` (другой каталог — `HARNESS_HOME`):

| Путь | Содержимое |
|---|---|
| `config.yml` | Настройки |
| `mcp.json` | stdio MCP-серверы |
| `providers.json` | Провайдеры, добавленные `harness providers` или в desktop; без ключей |
| `vault.json` | Ключи этих провайдеров, зашифрованные AES-256-GCM |
| `vault.key` | Мастер-ключ, только при `HARNESS_MASTER_KEY_STORE=file`; иначе он в Keychain |
| `sessions/<id>.jsonl` | Сохранённые сессии |
| `memory.jsonl` | Долговременная память |
| `knowledge/<id>/` | Коллекции базы знаний: манифест, текст фрагментов и векторы; папка `00000000-…` — векторы записей памяти, без текста |
| `history` | История ввода REPL |
| `logs/harness.log` | Лог; в консоль логи не пишутся |

## Если не запускается

| Симптом | Что проверить |
|---|---|
| `harness executable not found at …` | Бинарник не собран (`./gradlew :harness-bootstrap:nativeCompile`) или неверный `HARNESS_BINARY` |
| `cannot execute binary file` / `Bad CPU type` | Бинарник собран под другую платформу; соберите на этой машине |
| macOS: «невозможно проверить разработчика» | `xattr -d com.apple.quarantine <путь>` |
| Ошибка соединения с Ollama | Ollama запущена, адрес совпадает с `HARNESS_OLLAMA_BASE_URL` |
| Модель не найдена | `ollama pull <тег>`, тег совпадает с `--model` / `HARNESS_MODEL`; для Claude — `harness list --provider anthropic` |
| «Провайдер anthropic недоступен» | Задайте `ANTHROPIC_API_KEY`; если ключ задан — Claude API его отклонил, проверьте ключ |
| «Модель эмбеддингов … не установлена» | `ollama pull qwen3-embedding:0.6b` |
| «Claude API недоступен на …» | Сеть и `ANTHROPIC_BASE_URL` |
| «Провайдер … отклонил API-ключ» / «не отвечает» | `harness providers test <id>`, затем `harness providers edit <id> --set-key` или `--base-url` |
| На Linux или в контейнере не сохраняется ключ провайдера | Нет Keychain: `HARNESS_MASTER_KEY_STORE=file` |
| «Claude Code (…) не запустился» | `claude --version`; harness ищет `claude` в `PATH`, затем в login shell — или задайте путь: `harness providers edit <id> --option executable=<путь>` |
| «the MCP server harness did not connect» | `claude` не подключился к MCP-серверу harness за `HARNESS_CLAUDE_CODE_STARTUP_TIMEOUT` (30 с); увеличьте его |
| Настройка из `config.yml` не действует | Проверьте отступы YAML; условные компоненты не переключаются (см. выше) |

Подробности ошибок — в `~/.harness/logs/harness.log`.
