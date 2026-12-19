# ADR-011. Настраиваемые провайдеры и хранение ключей

- **Статус:** принято; раздел «Клиент OpenAI-совместимых API» дополнен итогами spike
  (шаг 2 [custom-providers-plan.md](../custom-providers-plan.md))
- **Дата:** 2026-12-18
- **Контекст:** ADR-002, ADR-005, ADR-006 (частично заменяет), ADR-007,
  [custom-providers-plan.md](../custom-providers-plan.md), запрос «нужен функционал, чтобы я мог
  подключать через API любые LLM — Claude, GPT, Gemini, Grok, Kimi и т. д.; добавление
  провайдеров с конфигурацией (API key, URL); ключ должен храниться внутри приложения»

## Контекст

По ADR-006 набор провайдеров — перечисление `LlmProvider { OLLAMA, ANTHROPIC }`, а настройки
каждого — свойства Spring (`harness.anthropic.*`) и переменные окружения (`ANTHROPIC_API_KEY`).
Новый провайдер требует нового значения enum, модуля и пересборки, а второй ключ того же
провайдера завести нельзя. Пользователь хочет добавлять провайдеров сам, в desktop и в CLI, без
правки `config.yml` и переменных окружения, и хранить ключи в приложении.

Ограничения:

- native image (ADR-002): код и условия бинов фиксируются при сборке, данные — нет;
- модули провайдеров видят только ядро (ADR-005);
- desktop работает с одним долгоживущим backend по stdio JSON-RPC (ADR-007): изменения должны
  применяться без перезапуска;
- ключ нужен Java-backend и в CLI без desktop.

Большинство нужных провайдеров — OpenAI, Google Gemini, xAI Grok, Moonshot Kimi, DeepSeek,
Mistral, OpenRouter, Groq, а также локальные vLLM и LM Studio — принимают OpenAI-совместимый
Chat Completions API: `POST {baseUrl}/chat/completions` со стримингом SSE и native tool calling,
`GET {baseUrl}/models`.

## Решения

### 1. Вид провайдера и экземпляр провайдера

Понятие провайдера делится на два:

- **вид** — протокол, который умеет код: `ProviderKind { OLLAMA, ANTHROPIC, OPENAI_COMPATIBLE }`
  в `harness-application/model`. Фиксируется при сборке; новый вид — новый модуль
  `harness-adapter:<вид>`, как в ADR-005;
- **экземпляр** — то, что создаёт пользователь: `ProviderId` (slug `[a-z0-9-]{1,32}`, например
  `openai`, `grok-work`) с определением `ProviderDefinition`: название, вид, шаблон, адрес,
  модель по умолчанию, модели с окнами контекста, дополнительные заголовки, источник
  (`stored` или `env`).

`LlmProvider` удаляется. Там, где по ADR-006 шёл `LlmProvider`, — в Command/Query,
`ChatRequest`, `SessionInfo`, `ProviderInfo`, `ProviderState` и ошибках провайдера — идёт
`ProviderId`. Сессия и подписанные thinking-блоки привязаны к экземпляру, потому что у
экземпляров одного вида могут быть разные ключи, адреса и модели. Остальные решения ADR-006
действуют: провайдер — состояние runtime, смена провайдера начинает новую сессию, `/resume`
восстанавливает провайдера сессии, `ProviderState` непрозрачен для ядра.

Старые сессии: значения `OLLAMA` и `ANTHROPIC` в JSONL читаются как `ollama` и `anthropic`.

### 2. Фабрики вместо бинов-фасадов

`LlmProviderAdapters` остаётся контрактом одного экземпляра (chat, модели, окно, доступность).
Модуль вида реализует SPI-фабрику в `harness-application/port/out`:

```text
LlmProviderFactory
  ProviderKind kind()
  LlmProviderAdapters create(ProviderDefinition definition, Optional<Secret> apiKey)
```

Фабрика — бин Spring, экземпляр — обычный объект. `LlmProviderRegistry` в
`infrastructure/out/routing/` строит экземпляры из сохранённых определений и встроенных
`env`-экземпляров, пересобирает экземпляр при сохранении, смене ключа и удалении. Идущий ход
дорабатывает на старом экземпляре; его клиент закрывается после хода. Две фабрики одного вида —
ошибка старта, как раньше два фасада одного провайдера.

Свойства модулей (`harness.anthropic.*`, `harness.ollama-base-url`) остаются значениями по
умолчанию для экземпляров своего вида: `max-tokens`, `effort`, запасное окно контекста.

### 3. OpenAI-совместимый протокол — один модуль на многих провайдеров

Новый вид `OPENAI_COMPATIBLE` и модуль `harness-adapter:openai`:

- Chat Completions со стримингом и native tool calling; `tool_calls` собираются по индексам,
  аргументы проверяются как JSON до вызова инструмента;
- `reasoning_content` в дельтах (DeepSeek, Kimi, Grok и др.), `reasoning` (OpenRouter) и
  части `thinking` в content-списке (Mistral) показываются как thinking. Провайдеру в истории
  reasoning возвращается только там, где API этого требует: DeepSeek и Kimi с инструментами
  отвечают 400, если у сообщений ассистента нет прежнего `reasoning_content`. Для них reasoning
  ответа хранится в непрозрачном `ProviderState` сообщения, как подписи thinking у Claude, и
  уходит обратно как `reasoning_content`; ответу другого провайдера достаётся пустая строка.
  `reasoning_effort` отправляется моделям, отмеченным в шаблоне как reasoning, и сводится к
  ближайшему значению, которое принимает API шаблона;
- модели — `GET {baseUrl}/models`, а если endpoint не отвечает — список из определения;
- окно контекста: поле модели из `/models`, если провайдер его отдаёт (`context_length`,
  `context_window`, `max_input_tokens`) → окно модели в определении → запасное окно
  экземпляра.

Claude остаётся на нативном Messages API (`harness-adapter:anthropic`): adaptive thinking,
подписи thinking-блоков и `effort` через OpenAI-совместимый слой не передать. Gemini
подключается через OpenAI-совместимый endpoint Google; нативный Gemini API — вне рамок.

### 4. Клиент OpenAI-совместимых API

Официальный `com.openai:openai-java` с `baseUrl` экземпляра. Он собран тем же генератором, что
`anthropic-java` (OkHttp, Jackson 2, Kotlin), поэтому почти не добавляет транзитивных
зависимостей, а стек остаётся внутри модуля (ADR-005). Нестандартные поля провайдеров
читаются через `_additionalProperties()`.

**Итог spike** (`openai-java` 5.8.0, GraalVM 25, macOS arm64). Временный раннер в бинарнике
harness против mock-сервера OpenAI-совместимого API:

| Проверка | JVM | native |
|---|---|---|
| `models().list()`; `context_length` и `context_window` читаются из `_allProperties()` | ✅ | ✅ |
| Стрим: `reasoning_content` из `delta._allProperties()`, текст, два `tool_calls` вперемешку по индексам; `ChatCompletionAccumulator` собирает аргументы, `usage` и `finish_reason` | ✅ | ✅ |
| Запрос: `max_completion_tokens`, `reasoning_effort`, `stream_options.include_usage`, `tools` с JSON Schema из `FunctionParameters`, свой заголовок, `baseUrl` с путём `/v1` | ✅ | ✅ |
| 401 → `UnauthorizedException`, 404 → `NotFoundException`, 429 → `RateLimitException` (с `maxRetries(0)`); `code()` из тела ошибки | ✅ | ✅ |
| Отмена: `StreamResponse.close()` из другого потока останавливает чтение за 1–3 мс | ✅ | ✅ |
| AES-256-GCM с AAD, чужой AAD → `AEADBadTagException` | ✅ | ✅ |
| `/usr/bin/security add/find/delete-generic-password` через `ProcessBuilder` | ✅ | ✅ |

Что выяснилось:

- **Метаданные SDK неполные и огромные.** `openai-java-core` несёт `reflect-config.json` на
  18 410 записей (5,4 МБ), но в нём нет приватных `putAdditionalProperty` моделей, через
  которые Jackson пишет неизвестные поля: в native первый же `models().list()` падает с
  `MissingReflectionRegistrationError`. С этим файлом образ растёт с 219,4 до 333,7 МБ.
- **Решение.** Сборка исключает файл SDK (`--exclude-config '.*openai-java-core-.*\.jar'
  'META-INF/native-image/reflect-config\.json'`), а модуль `harness-adapter:openai` несёт свой
  `reachability-metadata.json`, собранный tracing-агентом GraalVM на WireMock-тестах модуля
  (в spike — 128 записей `com.openai`). Native smoke-тест проходит чат с инструментами, чтобы
  пропущенная запись была заметна сразу. С этим образ — 228,4 МБ (+9 МБ), старт `--version`
  не изменился (0,06–0,08 с против 0,06 с).
- **API 5.x.** Почти все поля моделей — `Optional` (`choices()`, `delta()`, `message()`,
  `function()`, `usage().promptTokens()`), кроме значений по умолчанию. Мапперы модуля
  проверяют наличие явно; отсутствующее поле — ошибка ответа провайдера, а не NPE.
- **Kotlin.** BOM `openai-java` поднимает Kotlin всего приложения с 2.3.21 до 2.4.21 и
  Jackson 2 — до 2.21.8; `anthropic-java` на JVM и в native работал с ними в spike. Live-тесты
  Claude прогоняются снова в шаге 7, когда модуль подключается к бинарнику.

Запасной клиент на `java.net.http` не понадобился.

### 5. Шаблоны

Каталог шаблонов — данные в коде модулей видов: Claude (Anthropic API), OpenAI, Google Gemini,
xAI Grok, Moonshot Kimi, DeepSeek, Mistral, OpenRouter, Groq и «Свой OpenAI-совместимый».
Шаблон задаёт вид, адрес, модель по умолчанию, известные окна моделей, отметку reasoning,
название поля лимита (`max_completion_tokens` или `max_tokens`) и ссылку на страницу ключей.
Отличия API, которые ядру знать не нужно, шаблон OpenAI-совместимого вида держит в модуле:
нужен ли API прежний reasoning, принимает ли он `stream_options` и какие значения
`reasoning_effort` знает.
Пользователю обычно достаточно ввести ключ; адрес и модель можно поменять. Определение
хранит имя шаблона, но не копию его значений по умолчанию, кроме изменённых пользователем:
обновление каталога доходит до старых экземпляров.

### 6. Где хранятся определения

`~/.harness/providers.json` — всё, кроме секретов: id, шаблон и только те значения, которые
пользователь изменил (название, адрес, модель по умолчанию, свои модели и окна, заголовки,
`fallbackContextLength`). Вид берётся из шаблона и в файл не пишется. Значение, равное значению
шаблона, не сохраняется и дальше следует шаблону; ядро дополняет настройки шаблоном при чтении
(`ProviderSettings` → `ProviderDefinition`), а экземпляр, шаблона которого нет в этой версии,
пропускается. Запись атомарная (временный файл и
`move`), права файла `0600`. Файл пишет только harness через use case'ы; `config.yml`
остаётся файлом пользователя и не перезаписывается.

### 7. Где хранятся ключи

Ключи хранятся в `~/.harness/vault.json`:

- каждый ключ зашифрован AES-256-GCM, nonce случайный на каждую запись, `ProviderId` —
  дополнительные аутентифицированные данные: ключ одного экземпляра нельзя подставить другому
  переносом записи в файле;
- мастер-ключ (256 бит) хранится в системном хранилище. На macOS это Keychain, generic password
  сервиса `dev.localllm.harness`; доступ — через `/usr/bin/security`, без нативных библиотек,
  что проще для native image. Windows Credential Manager и Linux Secret Service — позже, по
  тому же порту;
- без системного хранилища (Linux без Secret Service, контейнер) мастер-ключ лежит в
  `~/.harness/vault.key` с правами `0600`. `/providers` и desktop показывают предупреждение;
- в ядре — порт `SecretStorePort` и тип `Secret` без `toString()`, `equals` и сериализации.

Почему не Electron `safeStorage`: ключ нужен backend и CLI без desktop. Почему не все ключи
прямо в Keychain: один зашифрованный файл одинаково работает на всех ОС, а системное хранилище
нужно только для одного мастер-ключа.

От чего это защищает: ключи не лежат открытым текстом на диске, в резервных копиях, в
`config.yml`, в истории shell и в переменных окружения; копия `vault.json` без Keychain
бесполезна. От чего не защищает: процесс, запущенный от имени пользователя и имеющий доступ к
его Keychain, может получить мастер-ключ. Это сознательная граница: harness — локальное
приложение пользователя.

### 8. Ключ не утекает

- Ключ не появляется в `toString()`, логах (`harness.log`, NDJSON-лог desktop), сообщениях об
  ошибках и ответах RPC. RPC отдаёт только `hasKey` и последние 4 символа (`keyHint`); ключ
  есть только во входном параметре `provider.save`, и лог desktop его маскирует.
- CLI не принимает ключ аргументом, чтобы он не был виден в `ps` и истории shell: скрытый ввод
  JLine или `--api-key-stdin`.
- Ошибка 401 провайдера даёт `ProviderUnavailableException` с причиной
  `CREDENTIALS_REJECTED` без текста ответа провайдера, если тот содержит ключ.

### 9. Переменные окружения остаются

`ANTHROPIC_API_KEY`, `ANTHROPIC_BASE_URL` и `HARNESS_OLLAMA_BASE_URL` продолжают работать: из них
строятся встроенные экземпляры `anthropic` и `ollama` с источником `env`. Их нельзя изменить
или удалить в приложении. Сохранённый экземпляр с тем же id важнее встроенного. `ollama`
существует всегда, `anthropic` из окружения — только если задан ключ.
`HARNESS_PROVIDER` и `--provider` принимают id экземпляра.

### 10. Удаление экземпляра

Активный экземпляр удалить нельзя (`ActiveProviderDeletionException`). Удаление стирает
определение и ключ. Сессии удалённого экземпляра остаются в списке и читаются; продолжить их
можно, если снова добавить экземпляр с тем же id.

## Рассмотренные альтернативы

| Вариант | Почему нет |
|---|---|
| Новое значение `LlmProvider` на каждого провайдера | Новый провайдер требует пересборки; два ключа одного провайдера невозможны |
| Отдельный модуль на каждого провайдера (OpenAI, Grok, Kimi…) | Протокол один и тот же; различия укладываются в шаблоны |
| Spring AI OpenAI | Те же причины, что в ADR-006 для Claude; привязка к `ChatModel` Spring AI и его Jackson |
| Ключи в `config.yml` или переменных окружения | Открытый текст на диске и в окружении; запрос пользователя — хранить в приложении |
| Electron `safeStorage` | Недоступен backend и CLI без desktop |
| Каждый ключ отдельной записью Keychain | Только macOS; один мастер-ключ проще перенести на Windows и Linux |
| Шифрование мастер-паролем пользователя | Пароль при каждом запуске CLI; не подходит для desktop и скриптов |
| Пересоздание контекста Spring при изменении провайдеров | Медленно и сбрасывает сессию и MCP-подключения |

## Последствия

- Новый протокол — значение `ProviderKind`, модуль `harness-adapter:<вид>` с фабрикой и
  шаблонами. Новый провайдер на известном протоколе — шаблон или просто экземпляр без сборки.
- `LlmProvider` уходит из ядра, инфраструктуры и протокола desktop; CLI и RPC работают с
  `ProviderId`; `ProviderInfo` получает вид и название.
- Новые файлы в `~/.harness`: `providers.json`, `vault.json`, при необходимости `vault.key`.
- Новые use case'ы и методы RPC для определений провайдеров и проверки подключения; вкладка
  «Провайдеры» в desktop и команды `harness providers …` в CLI.
- Тексты ошибок провайдера называют экземпляр по его названию, а не по виду.
- Live-проверка OpenAI-совместимого вида — тег `live-openai`, только при наличии ключа.
