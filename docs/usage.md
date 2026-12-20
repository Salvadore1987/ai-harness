# Запуск и использование

Пошаговое руководство: от установки до работы в агентном режиме. Сборка — в
[build.md](build.md), запуск готового бинарника — в [run.md](run.md), справочник по опциям и
переменным окружения — в [README](../README.md).

## 1. Подготовка

1. Установите [Ollama](https://ollama.com) и запустите её (`ollama serve` или приложение Ollama).
2. Скачайте модель по умолчанию:

   ```bash
   ollama pull qwen3.5:27b
   ```

   Подойдёт и другая модель — её тег передаётся через `--model` или `HARNESS_MODEL`.
3. Для работы с Claude задайте ключ Claude API (без него провайдер `anthropic` недоступен,
   Ollama работает как обычно):

   ```bash
   export ANTHROPIC_API_KEY=sk-ant-...
   ```

   Если нужен только Claude, Ollama можно не устанавливать — запускайте с
   `--provider anthropic` или `HARNESS_PROVIDER=anthropic`. Другие API (OpenAI, Gemini, Grok,
   Kimi, DeepSeek, Mistral, OpenRouter, Groq, свой OpenAI-совместимый сервер) добавляются
   командой `harness providers add` — см. [раздел 6](#6-провайдер).
4. Для сборки из исходников нужны JDK 25 и GraalVM 25 (см. [build.md](build.md)); готовому
   бинарнику JDK не нужен.

Проверка, что Ollama доступна и модель на месте:

```bash
curl -s http://localhost:11434/api/tags | grep qwen3.5
```

## 2. Сборка и установка

Сборка и её настройка описаны в [build.md](build.md), установка и запуск готового бинарника —
в [run.md](run.md). Коротко:

```bash
./gradlew :harness-bootstrap:nativeCompile
ln -s "$PWD/bin/harness" ~/.local/bin/harness
```

## 3. Первый запуск

Перейдите в каталог проекта, с которым хотите работать, и запустите REPL:

```bash
cd ~/projects/my-app
harness
```

Строка-баннер показывает провайдера, модель, режим, состояние размышлений и рабочую
директорию. Вводите вопрос и нажимайте Enter — ответ печатается по мере генерации.

| Действие | Как |
|---|---|
| Многострочный ввод | `\` в конце строки или Alt+Enter |
| Остановить генерацию | Ctrl+C во время ответа |
| Выйти | `/exit`, Ctrl+D или дважды Ctrl+C на пустой строке |
| Список команд | `/help` |

## 4. Режимы работы

### Чат (по умолчанию)

Модель отвечает без доступа к файлам. Чтобы показать ей файл, приложите его через `@путь`
(Tab дополняет путь):

```text
› Найди ошибку в @src/main/java/Calc.java
```

### Агент

В агентном режиме модель сама читает и правит файлы, выполняет команды и скачивает страницы.
Включается флагом `--mode agent` или командой `/mode agent` прямо в REPL:

```text
agent› Почему падает CalcTest? Исправь и запусти тесты
⏺ read_file(src/test/java/CalcTest.java)
⏺ edit_file(src/main/java/Calc.java)
⏺ run_command(./gradlew test)
```

Каждый вызов инструмента виден в выводе, `edit_file` показывает diff. **Инструменты выполняются
без подтверждения**, поэтому запускайте агента в каталоге под git, чтобы изменения можно было
просмотреть (`git diff`) и откатить. Список доступных инструментов — `/tools`.

### Одиночный запрос

`-p` выполняет один запрос, печатает ответ в stdout и завершает работу с кодом 0 или 1 —
удобно для скриптов:

```bash
harness -p "Объясни, что такое CAP"
harness --mode agent -p "Что делает Calc.add?"
harness -p "Напиши сообщение коммита для этого diff: $(git diff)"
harness --mode agent -p "Сколько TODO в проекте?" > answer.txt  # вызовы инструментов уйдут в stderr
harness -p "Опиши паттерн Outbox в markdown" > outbox.md          # в файле только ответ
```

При перенаправленном stdout в файл попадает только текст ответа, без цветов. Строка
«✻ размышлял …», вызовы инструментов и ошибки остаются в консоли (stderr). Сохранить ответ из
REPL — `/save`, см. раздел «Сессии».

## 5. Сессии

Каждый диалог сохраняется в `~/.harness/sessions/<id>.jsonl`.

| Задача | Как |
|---|---|
| Продолжить последнюю сессию этой директории | `harness --resume` или `/resume` |
| Продолжить конкретную | `harness --resume <id>` или `/resume <id>` |
| Посмотреть сохранённые | `/sessions` |
| Удалить сохранённые сессии этой директории, кроме текущей | `/purge` |
| Начать новую, сохранив текущую | `/clear` |
| Сколько контекста занято | `/context` |
| Сжать историю вручную | `/compact` |
| Сохранить последний ответ в файл дословно | `/save [файл]`; без имени — `answer-<дата>-<время>.md` в рабочей директории |
| Выгрузить всю сессию в Markdown | `/export [файл]`; `--thinking` — с размышлениями, `--no-tools` — без вызовов инструментов, `--memory` — с памятью сессии; без имени — `session-<дата>-<время>.md` |

Сохранять ответ можно и словами в режиме `agent`: на просьбу «сохрани этот текст в notes.md»
модель вызывает `save_answer`. Инструмент копирует текст из истории сессии, поэтому файл
совпадает с показанным ответом, а модель не генерирует его заново. В режиме `chat` инструментов
нет, используйте `/save`. Из shell ответ сохраняется перенаправлением:
`harness -p "вопрос" > answer.md`. В файл попадает только ответ, размышления и вызовы
инструментов остаются в консоли.

Когда история занимает 80 % окна модели, старая часть автоматически заменяется сводкой.
`/export` всё равно выгружает сессию целиком: сжатые сообщения остаются в файле, а место
компакции отмечено вместе со сводкой. PDF из CLI не делается — например, `pandoc session.md -o
session.pdf`.
В Harness Desktop сессия выгружается и в PDF: «Экспорт…» в меню сессии, `⌘⇧E` или `/export`
([desktop.md](desktop.md#экспорт-сессии)).

## 6. Провайдер

Из коробки есть два провайдера: `ollama` (локальные модели) и `anthropic` (Claude API, если
задан `ANTHROPIC_API_KEY`). Любые другие API добавляются командой `harness providers add`
(ниже). Стартовый провайдер — `--provider` или `HARNESS_PROVIDER`, по умолчанию `ollama`.

```text
› /provider
  ПРОВАЙДЕР  СТАТУС      МОДЕЛЬ ПО УМОЛЧАНИЮ
* ollama     доступен    qwen3.5:27b
  anthropic  доступен    claude-opus-5-5
Сменить: /provider <имя> (начинает новую сессию)
› /provider anthropic
Провайдер: anthropic. Новая сессия; предыдущую можно продолжить через /resume
```

- Смена провайдера всегда начинает новую сессию с моделью по умолчанию нового провайдера;
  история не переносится.
- `/resume` возвращает сессию вместе с её провайдером и моделью: продолжить диалог с Claude
  можно и после `/provider ollama`.
- `/list`, `/model` и `/context` работают с моделями активного провайдера. `/ps` и `/stop` —
  только для Ollama.
- Без `ANTHROPIC_API_KEY` провайдер `anthropic` в списке помечен «недоступен», а
  `/provider anthropic` объясняет, что задать; текущая сессия не меняется.

Без входа в REPL: `harness --provider anthropic -p "вопрос"`, `harness list --provider anthropic`.

### Свои провайдеры

Провайдер добавляется по шаблону: шаблон задаёт адрес и модель по умолчанию, так что обычно
достаточно выбрать его и ввести ключ (без эха). Список шаблонов и ссылки на страницы ключей —
в [README](../README.md#провайдеры).

```text
$ harness providers add --preset deepseek
API-ключ DeepSeek (https://platform.deepseek.com/api_keys): ••••••••
Провайдер deepseek добавлен: DeepSeek, https://api.deepseek.com, модель deepseek-v4-pro, ключ ••••1234
Проверить: harness providers test deepseek. Выбрать: harness --provider deepseek или /provider deepseek
$ harness providers test deepseek
Проверяю deepseek (https://api.deepseek.com)…
Провайдер deepseek работает: моделей 2, ответ deepseek-v4-pro: OK
```

Любой OpenAI-совместимый сервер — vLLM, LM Studio или та же Ollama через `/v1` — подключается
шаблоном `openai-compatible`; ключ ему не обязателен:

```text
$ harness providers add local-qwen --preset openai-compatible --no-key \
    --base-url http://localhost:11434/v1 --model qwen3.5:27b --context qwen3.5:27b=32768
Провайдер local-qwen добавлен: OpenAI-compatible, http://localhost:11434/v1, модель qwen3.5:27b, без ключа
$ harness providers list
   ID          ВИД     МОДЕЛЬ       КЛЮЧ  ИСТОЧНИК   СТАТУС
*  ollama      ollama  qwen3.5:27b  —     окружение  доступен
   local-qwen  openai  qwen3.5:27b  —     сохранён   доступен
* — стартовый провайдер. Добавить: harness providers add
$ harness --provider local-qwen --mode agent
```

- `harness providers edit <id>` меняет только переданные значения (`--model`, `--base-url`,
  `--name`, `--header`, `--context`, `--reasoning`); `--set-key` спрашивает новый ключ.
- `harness providers remove <id>` удаляет провайдера и его ключ; провайдера, заданного
  стартовым, удалить нельзя.
- Ключ в аргументах не принимается: только скрытый ввод или `--api-key-stdin`
  (`cat key.txt | harness providers add --preset openai --api-key-stdin`).
- В REPL `/providers` показывает ту же таблицу, `/provider <id>` переключает (Tab дополняет id).
- Провайдеры хранятся в `~/.harness/providers.json`, ключи — зашифрованными в
  `~/.harness/vault.json`; мастер-ключ шифрования лежит в Keychain macOS
  ([ADR-011](adr/ADR-011-custom-providers-and-secrets.md)). Без Keychain задайте
  `HARNESS_MASTER_KEY_STORE=file`: мастер-ключ будет в `~/.harness/vault.key` с правами `0600`.
- Модели, отмеченные `--reasoning`, получают `reasoning_effort`; DeepSeek и Kimi возвращают
  свои рассуждения, и harness отправляет их обратно в следующих запросах, как требуют эти API.

В Harness Desktop то же самое — в настройках, вкладка «Провайдеры» ([desktop.md](desktop.md#провайдеры)).

### Claude Code

Провайдер `claude-code` отдаёт агентный ход установленному Claude Code CLI: модель и цикл
вызовов ведёт `claude`, а инструменты, память, skills и `INIT.md` — те же, что с другими
провайдерами. Нужен `claude`, в который выполнен вход (`claude /login`), или ключ Claude API.

```text
$ harness providers add --preset claude-code --model haiku
Провайдер claude-code добавлен: Claude Code, модель haiku, claude из PATH, вход по подписке (claude /login)
Подписку можно использовать только лично, со своим неизменённым claude. Если harness пользуются другие люди, нужен вход по ключу: harness providers edit claude-code --option auth=api-key --set-key
$ harness providers test claude-code
Проверяю claude-code (https://api.anthropic.com)…
Провайдер claude-code работает: моделей 5, ответ haiku: OK
$ cd ~/projects/calc && harness --provider claude-code --mode agent -p "Прочитай Calc.java через read_file и назови метод"
⏺ read_file(Calc.java)
  ⎿      1  class Calc {
         2    int multiplyByThree(int value) {
         3      return value * 3;
    … ещё 2 строк (--verbose — полностью)
Метод называется: **multiplyByThree**.
```

- Интерактивный `harness providers add` спрашивает вход и усилие (Enter — по умолчанию), а
  ключ — только для входа по ключу. Опции меняются через `--option ИМЯ=ЗНАЧЕНИЕ` и
  `--remove-option ИМЯ`: `executable` (путь к `claude`), `auth` (`subscription` или
  `api-key`), `effort` (`low` … `max`), `maxTurns`.
- **Подписка — только для личного использования** harness его владельцем со своим
  неизменённым `claude`. Если harness пользуются другие люди, переключите вход на ключ:
  `harness providers edit claude-code --option auth=api-key --set-key`. При входе по подписке
  harness убирает `ANTHROPIC_API_KEY` из окружения `claude`, чтобы ход не ушёл в оплату по API.
- Встроенные инструменты Claude Code и его MCP-серверы не используются: `claude` вызывает только
  инструменты harness через MCP-сервер на `127.0.0.1`, который harness поднимает на время
  процесса.
- Сессия держит один процесс `claude`. После перезапуска harness, `/resume` или смены модели
  процесс запускается снова с `--resume`, и Claude Code продолжает свою историю.
- `/compact` сжимает историю внутри Claude Code; `/context` после первого хода показывает
  токены запроса, окно модели и стоимость с запуска harness. `/ps` и `/stop` объясняют, что
  моделью управляет `claude`.
- Ctrl+C прерывает ход, в том числе посреди вызова инструмента.

## 7. Модель и размышления

```text
/model                 список моделей активного провайдера (то же, что /list)
/list [префикс]        модели активного провайдера; * — текущая; PID — у загруженных в Ollama
/ps [префикс]          модели в памяти Ollama: PID, размер, доля GPU, окно контекста, время до выгрузки
/stop <имя|PID>        выгрузить модель из памяти Ollama, не дожидаясь срока
/model <имя>           переключиться на другую модель активного провайдера
/think off             отключить режим размышлений (быстрее)
```

`/stop` действует как `ollama stop`: модель сессии не меняется, следующий запрос загрузит её
снова. PID — это процесс, в котором Ollama держит модель. Он виден, только если Ollama запущена на
этой же машине от того же пользователя; иначе в колонке «—», и остановить модель можно по имени.

То же при запуске: `harness --model <тег> --no-think`. Списки без входа в REPL —
`harness list` и `harness ps`. `--verbose` добавляет статистику
токенов и полный вывод инструментов.

У Claude размышления выключить нельзя: `/think off` и `--no-think` только скрывают их текст.
Глубину размышлений задаёт `HARNESS_ANTHROPIC_EFFORT` (`low` … `max`, по умолчанию `high`).

## 8. Настройка

Значения задаются переменными окружения или в `~/.harness/config.yml`; полная таблица — в
[README](../README.md#конфигурация). Частые случаи:

```bash
HARNESS_OLLAMA_BASE_URL=http://gpu-box:11434 harness   # Ollama на другой машине
HARNESS_NUM_CTX=32768 harness                          # меньше окно — меньше памяти
HARNESS_THINKING_DISPLAY=summary harness               # рассуждения одной строкой
HARNESS_PROVIDER=anthropic harness                     # стартовать с Claude
HARNESS_ANTHROPIC_MODEL=claude-sonnet-5-5 harness --provider anthropic  # другая модель Claude
HARNESS_ANTHROPIC_EFFORT=medium harness --provider anthropic            # быстрее и дешевле
```

Подключение MCP-серверов описано в [README](../README.md#mcp).

Постоянные правила для модели — файлы `INIT.md`: `~/.harness/INIT.md` для всех сессий и
`INIT.md` в папке проекта для его сессий ([README](../README.md#правила-initmd)). Файл
проекта проще всего начать командой `/init`: модель изучит проект и запишет сборку,
структуру и соглашения, дальше правьте его как обычный Markdown. Пример:

```markdown
- Отвечай по-русски и кратко.
- Сборка: ./gradlew build; тесты пиши по AAA.
- Не используй var.
```

`/init status` показывает, какие файлы действуют, `/context` — сколько контекста они занимают.

Короткие факты между сессиями хранит долговременная память
([README](../README.md#долговременная-память)): `/remember <текст>` — общий факт,
`/remember --project <текст>` — для этого проекта, `/memory` — список, `/forget <id>` —
удалить, `/memory export [файл]` — выгрузить в Markdown. Модель видит эти записи в каждом
ходе; `/memory off` выключает их для текущей сессии, `/memory on` включает снова, а
`harness --no-memory` запускает без памяти. Флаг сохраняется в сессии и возвращается при
`/resume`. Достаточно сказать «запомни, что…» — модель с tool calling сама вызовет
`memory_save`, и в выводе появится строка `◆ Запомнено …`; неверную запись удалит
`/forget <id>`.

Чтобы модель отвечала по вашим документам, соберите из них базу знаний
([README](../README.md#база-знаний)). Нужна модель эмбеддингов: `ollama pull qwen3-embedding:0.6b`.

```text
/kb add docs ~/projects/my-app/docs     коллекция для всех сессий; --project — только для этого проекта
/kb index docs                          проиндексировать; после правок файлов — ещё раз
Как выпустить релиз?                    модель сама вызовет knowledge_search
/kb search выпуск релиза                посмотреть, что находит поиск
/kb export docs                         архив docs.harness-kb.zip для другой машины или системы
/kb off                                 не искать в этой сессии
```

Когда модель искала, в выводе есть строка `◆ База знаний: фрагментов — …`; `--verbose` показывает
сами фрагменты. Разговор добавляется в базу знаний из Harness Desktop. Архив загружается командой
`/kb import <файл>`, в Qdrant и другие хранилища — по
[knowledge-export.md](knowledge-export.md). В архиве лежит текст документов.

Повторяющиеся задачи удобно оформить skill-ом ([README](../README.md#skills)): папка
`~/.harness/skills/commit-message/` с файлом `SKILL.md` (frontmatter `name`, `description` и
инструкции). Модель сама загрузит его, когда просьба подходит под описание, а вызвать вручную
можно командой `/commit-message [что сделано]`. Список — `/skills`, skills проекта лежат в
`.harness/skills/` его папки.

В Harness Desktop всё это доступно без командной строки ([desktop.md](desktop.md)): правила
`INIT.md` видны на вкладке «Контекст», `/init` есть в меню проекта; память — в настройках,
раздел «Память», и switch «Память» в шапке сессии; база знаний — в разделе «База знаний», под
своим switch и в командах `/kb`, `/kb search`, `/kb index`; skills — в меню `/`, палитре `⌘K` и
разделе настроек «Skills». Команды `/init`, `/memory`, `/remember`, `/forget`, `/skills` и
`/<skill>` работают в поле ввода так же, как в REPL.

## 9. Если что-то не работает

| Симптом | Что проверить |
|---|---|
| `harness executable not found` | Бинарник не собран: `./gradlew :harness-bootstrap:nativeCompile` |
| Ошибка соединения с Ollama | Ollama запущена, адрес совпадает с `HARNESS_OLLAMA_BASE_URL` |
| Модель не найдена | `ollama pull <тег>`, тег совпадает с `--model`; для Claude — `/list` показывает доступные модели |
| «Провайдер anthropic недоступен: задайте ANTHROPIC_API_KEY» | Ключ не задан в окружении процесса harness |
| «Claude API отклонил ключ» | Ключ неверный или отозван: проверьте `ANTHROPIC_API_KEY` |
| «Claude API недоступен на …» | Сеть и `ANTHROPIC_BASE_URL` |
| «Ошибка Claude API: Claude API rate limit reached …» | Превышен лимит запросов; повторите позже |
| «Провайдер … отклонил API-ключ» | Ключ неверный или отозван: `harness providers edit <id> --set-key` |
| «Провайдер … не отвечает, проверьте адрес и сеть» | Адрес API (`harness providers list`, `edit --base-url`) и сеть |
| «Провайдер … не знает модель по умолчанию» | `harness providers test <id>` покажет модели; `edit <id> --model <модель>` |
| «Настройки провайдера не приняты: …» | В скобках — что не так: адрес, модель, заголовок или нет ключа |
| «Провайдер … задан переменными окружения» | `ollama` и `anthropic` из `ANTHROPIC_API_KEY` меняются в окружении, не командой |
| «/ps не поддерживается провайдером anthropic» | Ожидаемо: модели Claude работают на стороне API |
| В колонке PID «—» у загруженной модели | Ollama на другой машине, в контейнере или от другого пользователя; `/stop <имя>` работает и без PID |
| Агент повторяет нечитаемые вызовы | Модель без нативного tool calling — задайте ей `text-json` в `tool-call-modes` (см. README) |
| `⚠ MCP-сервер «…» недоступен` | Команда из `~/.harness/mcp.json` запускается вручную; остальные инструменты работают |
| «Claude Code (…) не запустился: …» | `claude --version` в терминале; вход `claude /login` или ключ при `auth=api-key`; путь — `harness providers edit <id> --option executable=<путь>` |
| «Claude Code (…) завершил ход с ошибкой: …» | В тексте — ответ Claude Code: лимит подписки, неизвестная модель, `--max-turns` |
| «Модель эмбеддингов … не установлена» | `ollama pull qwen3-embedding:0.6b` (или модель из `HARNESS_KNOWLEDGE_EMBEDDING_MODEL`) |
| «Коллекция … проиндексирована другой моделью эмбеддингов» | `harness kb index <имя>` пересчитает векторы |
| Модель не ищет в базе знаний | `/kb` — включена ли она и есть ли документы в коллекции; `/kb search <запрос>` — что находит поиск |
| Первый запуск на macOS около 2 с | Система проверяет новый бинарник, следующие запуски быстрые |

Подробности ошибок — в `~/.harness/logs/harness.log`: в консоль логи не пишутся.
