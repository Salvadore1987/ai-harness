# План: провайдеры LLM с выбором в runtime (Ollama + Anthropic)

Архитектурные решения — [ADR-001](adr/ADR-001-architecture.md), native image —
[ADR-002](adr/ADR-002-native-image.md), модули провайдеров —
[ADR-005](adr/ADR-005-llm-adapter-modules.md). Предварительный этап —
[adapter-modules-plan.md](adapter-modules-plan.md) ✅. Общие правила и Definition of Done — как в
[implementation-plan.md](implementation-plan.md). Выполненные задачи отмечаются ✅.

## Цель

Harness работает с несколькими провайдерами LLM: Ollama (локально) и Claude API (Anthropic).
Оба провайдера собираются в бинарник всегда, активный выбирается в консоли командой
`/provider`. Каждый провайдер видит только свои модели: при активной Ollama `/list` и `/model`
работают с моделями Ollama, при активном Anthropic — с моделями Claude. Смена провайдера
начинает новую сессию.

## Решения

| Вопрос | Решение | Почему |
|---|---|---|
| Выбор провайдера | Состояние runtime (`/provider`, `--provider`, `HARNESS_PROVIDER`), не `@ConditionalOnProperty` | Spring AOT вычисляет условия бинов при сборке native image (ADR-002): переключение свойством потребовало бы пересборки |
| Набор провайдеров | Перечисление `LlmProvider { OLLAMA, ANTHROPIC }` в `application/model` | Провайдеры фиксируются при сборке; enum даёт исчерпывающий `switch` |
| Передача провайдера | Провайдер идёт рядом с моделью в Command/Query и `ChatRequest`, как сейчас идёт модель; текущее значение хранит `ReplSession` | Порты остаются без скрытого глобального состояния; ядро тестируется на фейках |
| Маршрутизация | SPI провайдера — интерфейс в `harness-application/port/out`; его реализуют модули `harness-adapter:<провайдер>`, а маршрутизаторы в `infrastructure/out/routing/` реализуют порты `port/out` поверх списка SPI-бинов | Слой application не знает о конкретных провайдерах; модули адаптеров видят только ядро (ADR-005), поэтому SPI в инфраструктуре был бы им недоступен |
| Код провайдеров | Ollama — `harness-adapter:ollama`, Claude — `harness-adapter:anthropic`; настройки и native hints — в модуле провайдера | Стек SDK (Jackson 2, Kotlin, OkHttp) не попадает в инфраструктуру и модуль Ollama |
| Смена провайдера | Всегда новая сессия; модель — модель по умолчанию нового провайдера | Thinking-блоки Claude не переносимы, окна контекста несопоставимы (64K против 1M) |
| Клиент Claude | Официальный Anthropic Java SDK (`com.anthropic:anthropic-java`), не Spring AI | Нужны adaptive thinking, `effort`, `fallbacks`, типизированные ошибки; Spring AI отстаёт от API |
| Refusal-fallbacks | Не включаются; `stop_reason: "refusal"` возвращается пользователю как ошибка | Решение владельца проекта |
| `effort` | `high` по умолчанию, настраивается | Дефолт Opus 5.5 — `medium`; для агентного режима нужен `high` |
| Нет `ANTHROPIC_API_KEY` | Бин создаётся, провайдер помечается недоступным; `/provider anthropic` — понятная ошибка, активный провайдер не меняется | Работает в native без условных бинов |

## Вне рамок

Серверные инструменты Anthropic (web search, code execution), prompt caching, серверная
компакция, Batch API, Bedrock/Vertex/Foundry, fast mode, режим `text-json` для Claude (только
native tool calling), перенос истории между провайдерами.

## Задачи

Перед шагом 2 выполнен рефакторинг [adapter-modules-plan.md](adapter-modules-plan.md) ✅:
адаптеры провайдеров переехали в модули `harness-adapter:ollama` и
`harness-adapter:anthropic`, шаги ниже уточнены под эту раскладку.

1. ✅ **Spike SDK в native image.** `anthropic-java` 3.2.0 подключён в
   `gradle/libs.versions.toml` и `harness-infrastructure/build.gradle.kts`. BOM Spring Boot
   поднимает транзитивные Jackson 2 до 2.21.7 и Kotlin до 2.3.21; с Jackson 3 конфликтов нет.
   Временный раннер в native-образе против локального mock-сервера: `models().list()` и
   `retrieve()` (включая `max_input_tokens` и `capabilities`), 404 → `NotFoundException`,
   SSE-стрим с thinking + `signature_delta`, text и `tool_use` с `input_json_delta` через
   `MessageAccumulator`; запрос с adaptive thinking, `effort`, `eager_input_streaming`
   сериализуется верно. Дополнительные reachability hints не понадобились, старт native
   `--version` — 0.05 с, как до изменения. Раннер удалён, в коде только зависимость.
   *Обновление:* зависимость перенесена в `harness-adapter/anthropic/build.gradle.kts`
   (adapter-modules-plan, шаг 3).
2. ✅ **Ядро: провайдер как понятие.** В `harness-application`:
   - `model/LlmProvider`, поле `provider` в `ChatRequest`, `SessionInfo` и в Command/Query,
     где уже есть модель (`SendMessageCommand`, `RunAgentTurnCommand`, `SwitchModelCommand`,
     `ToggleThinkingCommand`, `CompactSessionCommand`, `ListModelsCriteria`,
     `ContextUsageCriteria`);
   - порты `ModelCatalogPort`, `ContextBudgetPort` принимают провайдера; новый
     `ProviderCatalogPort` (провайдеры, доступность, модель по умолчанию);
   - `SwitchProviderUseCase` + `SwitchProviderCommand` → `ProviderResult` (провайдер, модель
     по умолчанию), `ListProvidersQuery` + `ListProvidersCriteria` → `ProviderSummaryResult`;
   - `ProviderUnavailableException` (диапазон `500xxx`), маппинг в `TurnApplicationMapper`;
   - wiring в `BeanConfig`, unit-тесты сервисов на фейках портов (AAA).

   *Итог и отличия от плана:* `ProviderInfo(provider, available, defaultModel)` в `model`,
   `ProviderCatalogPort.listProviders()`; `ListProvidersCriteria(activeProvider)` отмечает
   активного провайдера в `ProviderSummaryResult.active`, список идёт в порядке `LlmProvider`.
   `SessionSummaryResult` тоже получил `provider` — он нужен `/resume` (шаг 5). Код
   `ProviderUnavailableException` — `500003`. Компактор и `ContextMeter` принимают провайдера
   рядом с моделью. Чтобы новые use case'ы связывались в `BeanConfig`, добавлен временный
   `infrastructure/out/routing/ProviderCatalogAdapter`: Ollama доступна с `harness.model`,
   Anthropic недоступен с моделью `claude-opus-5-5` — шаг 3 переводит его на SPI, шаг 4 — на
   настройки. До следующих шагов провайдер везде Ollama: `ReplSession` (шаг 6), команда
   `list` (шаг 6), meta-строка JSONL (`JsonlLineMapper`, шаг 5); Ollama-адаптеры аргумент
   провайдера не проверяют. Фейки ядра: `FakeProviderCatalogPort`, `FakeModelCatalogPort`
   с моделями одного провайдера. Тестов 296 (+10); `clean check`, live (8), native smoke (8)
   и REPL на native-бинарнике (чат, `/list`, `/model`, `/think`, `/context`, `/compact`,
   `/resume`) зелёные.
3. ✅ **Маршрутизация в инфраструктуре.** SPI `LlmProviderAdapters` (провайдер, chat, catalog,
   context budget, доступность) — интерфейс в `harness-application/port/out`, без Spring;
   реализацию для Ollama даёт `harness-adapter:ollama`. Маршрутизаторы `RoutingChatModelAdapter`,
   `RoutingModelCatalogAdapter`, `RoutingContextBudgetAdapter`, `ProviderCatalogAdapter` в
   `out/routing/` выбирают адаптер по провайдеру из запроса; `cancelActive` уходит к провайдеру
   текущего стрима. Ollama-адаптеры в `harness-adapter:ollama` переводятся с портов на SPI без
   изменения поведения; `RunningModelsPort` остаётся за Ollama. Маршрутизаторы видят
   провайдеров только через SPI: правило ArchUnit «`..infrastructure..` не зависит от
   `..adapter..`» уже действует.
   *Итог и отличия от плана:* `LlmProviderAdapters` — один плоский интерфейс (`provider`,
   `isAvailable`, `defaultModel`, `stream`, `cancelActive`, `listModels`, `findModel`,
   `contextLength`) без параметра провайдера в методах. Ollama реализует его фасадом
   `OllamaProviderAdapters`; `OllamaChatAdapter`, `OllamaModelCatalogAdapter` и
   `OllamaContextBudgetAdapter` больше не реализуют порты, поэтому в контексте ровно один бин
   каждого порта — маршрутизатор. Общий поиск — `out/routing/LlmProviderRegistry` (два модуля
   на одного провайдера — ошибка при старте; провайдер без модуля или недоступный —
   `ProviderUnavailableException`). `ProviderCatalogAdapter` перечисляет только провайдеров с
   модулем (MapStruct `ProviderInfoMapper`), так что временная запись Anthropic с моделью в
   коде из шага 2 ушла. Модель по умолчанию Ollama — новое поле `OllamaProperties.model` на том
   же ключе `harness.model`. `AgentLiveIT` идёт через `RoutingChatModelAdapter`. Тестов 305
   (+9, фейк SPI — `FakeLlmProviderAdapters`); `clean check`, live (8), native smoke (8) и REPL
   на native-бинарнике (чат, `/list`, `/ps`, `/model`, `/context`, агентный ход с `read_file`,
   `/resume`) зелёные.
4. ✅ **Настройки.** `HarnessProperties`: `provider` (стартовый, по умолчанию `ollama`).
   `AnthropicProperties` в `harness-adapter:anthropic` (префикс `harness.anthropic`):
   `apiKey` (`${ANTHROPIC_API_KEY:}`), `baseUrl`, `model` (по умолчанию `claude-opus-5-5`),
   `maxTokens` (64000), `effort` (по умолчанию `high`); регистрируется в конфигурации модуля
   вместе с его `RuntimeHintsRegistrar`, как `OllamaProperties`. Серверные `fallbacks` не
   включаются. `harness.model` (`HarnessProperties`) и `harness.ollama-base-url`
   (`OllamaProperties`) остаются настройками Ollama — без поломки `config.yml` пользователей.
   Обновить `application.yml`; ключ не логируется и не попадает в сообщения об ошибках.
   *Итог и отличия от плана:* `HarnessProperties.provider` (`HARNESS_PROVIDER`, по умолчанию
   `ollama`) пока только читается — стартовый провайдер применяет CLI в шаге 6.
   `AnthropicProperties`: `apiKey` (`ANTHROPIC_API_KEY`, пустой — провайдер недоступен),
   `baseUrl` (`ANTHROPIC_BASE_URL`, по умолчанию `https://api.anthropic.com`), `model`
   (`HARNESS_ANTHROPIC_MODEL`), `maxTokens` (`HARNESS_ANTHROPIC_MAX_TOKENS`, 1–128000),
   `effort` (`HARNESS_ANTHROPIC_EFFORT`: `low`/`medium`/`high`/`xhigh`/`max`). `toString()`
   записи не содержит ключа — только `<set>` или `<empty>`. `AnthropicConfig` связывает запись
   и регистрирует `AnthropicNativeHints`; модулю добавлены Spring Boot starter, validation и
   configuration processor. Модель Ollama по умолчанию уже читается в `OllamaProperties.model`
   (шаг 3). Тестов 309 (+4: binding и маскирование ключа, значения из `application.yml` в
   `HarnessApplicationIT`); `clean check`, live (8) и native smoke (8) зелёные. В бинарнике
   неверный `HARNESS_PROVIDER` останавливает старт (код 1, причина в `harness.log`), ключ не
   появляется ни в выводе, ни в логе. Из-за `lazy-initialization` `AnthropicProperties`
   связывается и валидируется при первом использовании: пока бин никто не читает, неверные
   `effort` или `max-tokens` не мешают старту — их проверит адаптер Claude (шаг 7).
5. ✅ **Сессии.** `JsonlSessionCatalogAdapter` и `JsonlLine` хранят провайдера; старые файлы без
   поля читаются как `OLLAMA`. `/resume` восстанавливает провайдера и модель сессии, а для
   недоступного провайдера сообщает об ошибке и оставляет текущую сессию.
   *Итог и отличия от плана:* meta-строка `JsonlLine` получила поле `provider`, а
   `JsonlLineMapper` читает его с `defaultValue = "OLLAMA"`. `ResumeSessionService` (теперь с
   `ProviderCatalogPort`) бросает `ProviderUnavailableException` до переключения, поэтому
   `/resume` и `--resume` не трогают текущую сессию. `ReplSession.resume` восстанавливает
   провайдера; `/resume` берёт модель сессии и проверяет её через
   `ModelSlashCommands.applySessionModel` (возможности модели, `Модель: …`) — раньше `/resume`
   в REPL оставлял текущую модель. Из шага 6 сюда переехал `ProviderErrorHandler`: без него
   `/resume` не смог бы объяснить ошибку («Провайдер anthropic недоступен: задайте
   ANTHROPIC_API_KEY»). Тестов 315 (+6); `clean check`, live (8), native smoke (8) зелёные.
   На native-бинарнике: старая сессия без поля продолжается как Ollama, новая пишет
   `"provider":"OLLAMA"`, сессия Anthropic без ключа — ошибка, текущая сессия сохраняется.
6. ✅ **CLI.** `/provider` без аргумента — список провайдеров с доступностью и отметкой
   активного; `/provider <name>` — `SwitchProviderUseCase`, затем новая сессия
   (`StartSessionUseCase`) и модель по умолчанию в `ReplSession`. Флаг `--provider` у
   `HarnessCommand` и `list`; `/ps` для Anthropic отвечает «не поддерживается». Автодополнение
   в `SlashCommandCompleter`, `/help`, маппинг в `ReplCliMapper` (`ProviderErrorHandler` уже
   есть — шаг 5).
   *Итог и отличия от плана:* команда — отдельный `ProviderSlashCommands`; после смены
   провайдера модель по умолчанию проверяется через `ModelSlashCommands.applySessionModel`, как
   после `/resume`. `/provider` с уже активным провайдером сессию не меняет; неизвестное имя —
   подсказка со списком. Имена провайдеров без учёта регистра разбирает `LlmProviderConverter`
   (он же конвертер picocli). `--provider` (по умолчанию `harness.provider`) применяется только
   к новой сессии: `--resume` продолжает провайдера сессии; `--model` по-прежнему перекрывает
   модель. `harness list --provider P` отмечает модель по умолчанию провайдера и для
   недоступного провайдера завершается с кодом 1. `ReplSession.applyProvider`, баннер REPL
   показывает провайдера; `ReplCliMapper`: `toSwitchProviderCommand`,
   `toListProvidersCriteria`. Сообщение о пустом списке моделей зависит от провайдера
   (`ollama pull` — только для Ollama). Подкоманда `harness ps` остаётся Ollama-only. Фейк
   `FakeModelCatalogPort` получил `withModels` и модель `CLAUDE`, `CliTestContext` — конструктор
   с провайдерами. Тестов 327 (+12); `clean check` и native smoke (8) зелёные. На
   native-бинарнике: `/provider` (список, отметка активного), `/provider anthropic` без ключа —
   ошибка, сессия не меняется; `/provider ollama` — «уже активен»; `--provider openai` — ошибка
   использования; `list --provider anthropic` и `--provider anthropic -p` — код 1. Пока модуля
   Anthropic в SPI нет (шаги 7–8), `/provider` показывает только Ollama, а `anthropic`
   недоступен даже с ключом; переключение на доступного провайдера покрыто тестами на фейках.
7. ✅ **`AnthropicChatAdapter`** (модуль `harness-adapter:anthropic`, пакет
   `dev.localllm.harness.adapter.anthropic`). Стриминг SDK → `ChatChunk` (thinking, text, tool_use с
   `eager_input_streaming` и проверкой input по схеме). Отмена закрывает стрим; обрыв после
   первого чанка — `INTERRUPTED`, как у Ollama. Обработка `stop_reason`: `refusal` →
   `LlmResponseException` с категорией, `max_tokens` — частичный ответ. Thinking на Opus 5.5
   отключить нельзя (`disabled` → 400), поэтому `/think` управляет показом: `adaptive` +
   `display: "summarized"` против `"omitted"`; глубина — `effort` из настроек. Мапперы
   MapStruct в `adapter/anthropic/mapper/` (MapStruct и processor добавить в
   build-скрипт модуля): `ChatMessage` ↔ `MessageParam`, `ToolSpec` → `Tool`,
   usage → `TokenUsage`.
   *Итог и отличия от плана:* стрим читается через асинхронный клиент SDK
   (`client.async().messages().createStreaming`): вызывающий поток только ждёт конца, поэтому
   отмена возвращает `CANCELLED` сразу, даже пока запрос ждёт заголовков ответа, и закрывает
   стрим; поздние события после отмены отбрасываются. Клиент — бин `AnthropicClient` в
   `AnthropicConfig`, собирается только из настроек (ключ, `baseUrl`), не из окружения SDK.
   Thinking всегда `adaptive`, `/think` переключает `display` (`summarized`/`omitted`), `effort`
   и `max_tokens` — из `AnthropicProperties`; системные сообщения истории уходят в `system`.
   История: результаты инструментов идут блоками `tool_result` в user-сообщении, соседние
   сообщения одной стороны сливаются (параллельные вызовы — одним сообщением), пустой текст не
   отправляется, вызов `parse_error` и его результат передаются текстом. Инструменты — с
   `eager_input_streaming`; input накапливает `toolcall/ToolUseCollector` и строго разбирает в
   конце ответа, `ToolInputValidator` проверяет верхний уровень схемы (объект, `required`, `type`,
   `additionalProperties: false`). Если хоть один вызов ответа невалиден, вызовы не
   возвращаются, а `toolCallError` объясняет причину — агентный цикл отвечает `TOOL_ERROR`.
   `stop_reason`: `max_tokens` и `model_context_window_exceeded` — `INTERRUPTED` без вызовов,
   `refusal` — `LlmResponseException` «Claude declined the request (category: …): …» (в ядро
   добавлен конструктор `LlmResponseException(String)`), стрим без `stop_reason` —
   `INTERRUPTED` (или ошибка, если не пришло ничего). Usage: prompt = `input_tokens` + cache
   read/creation из `message_start`, completion — `output_tokens` последнего `message_delta`.
   Мапперы MapStruct: `ChatMessageAnthropicMapper`, `ToolSpecAnthropicMapper`,
   `UsageAnthropicMapper` (только в сторону API — обратный маппинг не нужен). JSON в модуле —
   Jackson 3 (`JsonMapper.shared()`), в SDK передаются `Map`/`List` через `JsonValue.from`:
   правило ArchUnit `noJackson2` запрещает Jackson 2 и в модулях адаптеров. В модуль добавлены
   MapStruct, `slf4j-api`, `jackson-databind` (Jackson 3), WireMock в тесты. Ошибки SDK пока
   переводит минимальный `AnthropicErrorTranslator` (всё → `LlmResponseException`); цепочку
   типизированных исключений и тексты в CLI («Ошибка Ollama: …» в `LlmErrorHandler`) делает
   шаг 8. Фасад SPI `AnthropicProviderAdapters` тоже появится в шаге 8 вместе с каталогом,
   поэтому в бинарнике Anthropic пока недоступен. SDK 3.2.0 отправляет ключ заголовком
   `Authorization: Bearer`. Тестов 347 (+20: WireMock IT адаптера — thinking/text, тело запроса,
   `tool_use`, невалидный input, `max_tokens`, `refusal`, обрыв без `stop_reason`, 401, отмена
   до заголовков; unit-тесты маппера истории и валидатора); `clean check` и native smoke (8)
   зелёные. Живой проверки не было — `ANTHROPIC_API_KEY` не задан; асинхронный путь SDK в
   native-образе проверит шаг 10.
8. ✅ **Каталог, бюджет контекста, ошибки Anthropic** (там же). `AnthropicModelCatalogAdapter` —
   `models.list()` / `retrieve()` (404 → пусто), capability `THINKING` и `TOOLS`;
   `AnthropicContextBudgetAdapter` — `max_input_tokens` с кэшем, fallback на `numCtx`;
   `AnthropicErrorTranslator` — цепочка типизированных исключений SDK: 401 → недоступен
   (неверный ключ), 404 → `ModelNotFoundException`, 429/5xx → `LlmResponseException`,
   соединение → `LlmUnavailableException`.
   *Итог и отличия от плана:* фасад SPI `AnthropicProviderAdapters` (доступен при непустом
   ключе, модель по умолчанию — `harness.anthropic.model`) подключает Claude к маршрутизаторам:
   `/provider` показывает anthropic, `/list`, `/model`, `/context` и `list --provider anthropic`
   работают. Каталог обходит все страницы `models.list()` (`autoPager`); маппер MapStruct
   `ModelInfoAnthropicMapper`: имя — `id`, параметры и квантование — `-`, `TOOLS` всегда,
   `THINKING` — по `capabilities.thinking.supported` (нет поля — нет `THINKING`). Бюджет кэширует
   только полученный `max_input_tokens`; ошибка или отсутствие поля — fallback без кэша. Fallback —
   новая настройка `harness.anthropic.fallback-context-length`
   (`HARNESS_ANTHROPIC_FALLBACK_CONTEXT_LENGTH`, по умолчанию `harness.context.num-ctx`): модуль
   Anthropic не видит `OllamaProperties`. Чтобы CLI не писал «Ошибка Ollama» про Claude,
   `LlmUnavailableException`, `LlmResponseException` и `ModelNotFoundException` получили
   обязательный `LlmProvider`, а `ProviderUnavailableException` — причину `Reason`
   (`NOT_CONFIGURED`, `CREDENTIALS_REJECTED`). Транслятор: 401 → `ProviderUnavailableException`
   с `CREDENTIALS_REJECTED`, 404 в стриме → `ModelNotFoundException`, 429 → «rate limit», прочие
   статусы (5xx, 529) → `LlmResponseException` со статусом, `AnthropicIoException`/
   `ConnectException`/`UnknownHostException` → `LlmUnavailableException` с `baseUrl`. Тексты CLI:
   «Claude API недоступен на … Проверьте сеть и ANTHROPIC_BASE_URL», «Ошибка Claude API: …»,
   «Модель … не найдена в Claude API. Доступные модели: /list», «Провайдер anthropic недоступен:
   Claude API отклонил ключ, проверьте ANTHROPIC_API_KEY». После 401 провайдер не помечается
   недоступным до конца запуска — каждый запрос получает ту же ошибку. Тестов 369 (+22: WireMock IT
   каталога, бюджета и ошибок стрима 401/404/429/500/529/нет соединения, тест фасада, тесты
   обработчиков CLI); `clean check` и native smoke (8) зелёные. На native-бинарнике против
   локального mock Models API: `list --provider anthropic` (модели, отметка по умолчанию,
   возможности), неверный ключ, недоступный адрес и пустой ключ — код 1 с понятным текстом; REPL:
   `/provider` (anthropic доступен), `/provider anthropic`, `/model` с неизвестной моделью,
   `/context` (1000000 из `max_input_tokens`), `/provider ollama`. Живого API не было —
   `ANTHROPIC_API_KEY` не задан.
9. ✅ **Thinking-блоки в агентном цикле (риск).** API требует вернуть thinking-блоки с подписью в
   ассистентском сообщении с `tool_use`, а `ChatMessage` и JSONL их не хранят; компакция
   переписывает историю, и для аккаунтов после 2026-08-31 это 400 (preserved thinking).
   Решение: непрозрачное поле состояния провайдера в `ChatMessage` и `JsonlLine` (thinking-блоки
   с подписью), которое передаётся обратно без изменений; старые сессии читаются без него.
   Компакция для Claude не редактирует сообщения с этим полем, а заменяет историю целиком
   новой сводкой. Поведение проверить на живом API.
   *Итог и отличия от плана:* по документации preserved thinking блок привязан к своему
   префиксу — `system`, `tools` и всем сообщениям до него; его меняет не только компакция, но и
   сводка в `system`, смена `/mode` (другой набор инструментов) и подключение MCP-серверов.
   Поэтому вместо особой компакции — общая проверка префикса в адаптере. Ядро: запись
   `model/ProviderState(provider, data)`, поле `providerState` в `ChatMessage` и `ChatCompletion`
   (старые конструкторы сохранены), `AgentLoopService` и `SendMessageService` кладут состояние
   ответа в ассистентское сообщение. Хранение: `JsonlLine.providerState`
   (`dto/JsonlProviderState`, нет поля — нет состояния), в памяти — метаданные Spring AI
   `AssistantMessage` (`ChatMessageMemoryMapper.PROVIDER_STATE`); компакция дописывает строку и
   оставленные сообщения сохраняют состояние. Адаптер Claude (`thinking/`):
   `ContentBlockRecorder` пишет из стрима все блоки ответа по порядку (thinking с подписью, в том
   числе пустой при `display: omitted`, `redacted_thinking`, text, `tool_use`);
   `StoredTurnCodec` хранит их как `dto/StoredTurn(version, prefix, blocks)` (Jackson 3, native
   hints) вместе с SHA-256 префикса запроса (`PrefixDigest`: `system`, `tools`, сообщения через
   `toString()` типов SDK). Состояние есть только у завершённого ответа с thinking без ошибки
   разбора вызовов. `HistoryAssembler` (сюда переехало слияние соседних сообщений из маппера)
   отправляет сохранённый ответ блоками в исходном порядке, а thinking — только если ответ
   начинает API-сообщение и дайджест всего до него совпадает с сохранённым; иначе thinking
   опускается, текст и вызовы остаются. Дайджест учитывает и оставленный ранее thinking, поэтому
   опускаются только старые недействительные блоки, без «дыр» между действительными, а thinking
   ответов после изменения снова отправляется. `prefix_mismatch_behavior` не используется.
   Тестов 383 (+14: assembler — цикл инструментов, смена `system` и `tools`, старый недействительный
   и новый действительный thinking, чужой провайдер; кодек; WireMock IT — подпись уходит обратно в
   цикле, пустой thinking при `omitted`, нет состояния без thinking и при `max_tokens`; агентный
   цикл; JSONL и компакция); `clean check` и native smoke (8) зелёные. На native-бинарнике против
   mock Messages API: агентный ход с `read_file` — второй запрос несёт
   `thinking(sig-1) → text → tool_use`; `--resume` в новом процессе отправляет обе подписи;
   `--mode chat` в той же сессии (без инструментов) — весь thinking опущен, текст и вызовы на
   месте. Живого API не было — `ANTHROPIC_API_KEY` не задан; проверка на живом API и на 400
   `bound to a different conversation` — шаг 10. Замечено для шага 10: в режиме chat история с
   `tool_use`/`tool_result` уходит без `tools` — это было и до шага 9, проверить на живом API.
10. ✅ **Тесты и проверка.** WireMock IT в модуле `harness-adapter:anthropic`: SSE-стрим, tool_use, отмена, обрыв, `refusal`,
    401/404/429/529 (по образцу `OllamaChatAdapterIT`); unit-тесты маршрутизаторов и мапперов;
    live IT с тегом `live`, только при заданном `ANTHROPIC_API_KEY`. Порог JaCoCo модуля
    Anthropic — 50 %, как у Ollama. `./gradlew clean check` (ArchUnit, JaCoCo-пороги), `-PincludeTags=native`. Ручной сценарий: `/provider anthropic`
    → новая сессия → `/list` показывает только Claude → агентный ход с инструментом →
    `/provider ollama` → `/resume` сессии Claude.
    *Итог и отличия от плана:* WireMock IT из шагов 7–9 уже покрывали SSE, `tool_use`, отмену,
    `refusal` и 401/404/429/500/529; добавлены обрыв соединения после первого чанка (сырой
    `ServerSocket` обещает больше байт, чем отдаёт: `INTERRUPTED`, частичный ответ, без состояния
    провайдера) и пустой стрим (`LlmResponseException`), unit-тесты `ToolSpecAnthropicMapper` и
    `UsageAnthropicMapper`. Маршрутизаторы уже покрыты `ProviderRoutingTest` (шаг 3), новых тестов
    там не понадобилось. Сборка адаптеров для тестов вынесена в `AnthropicTestSupport`
    (`chatAdapter`, `catalogAdapter`). `AnthropicLiveIT` (тег `live`,
    `@EnabledIfEnvironmentVariable(ANTHROPIC_API_KEY)`; модель — `HARNESS_ANTHROPIC_MODEL`):
    стрим чанками с usage, цикл инструментов с возвратом подписанного thinking, история с
    `tool_use`/`tool_result` без `tools` (вопрос из шага 9), каталог и `max_input_tokens`.
    Порог JaCoCo модуля Anthropic — 50 % (покрытие инструкций 92 %). Тестов 389 (+6);
    `clean check`, native smoke (8), live Ollama (8) зелёные; `AnthropicLiveIT` (4) пропущен —
    `ANTHROPIC_API_KEY` не задан. Ручной сценарий на native-бинарнике против локального mock
    Claude API и живой Ollama: `list --provider anthropic` — только модели Claude; агентный ход
    `--provider anthropic --mode agent -p` с `read_file`; `--resume` в новом процессе
    отправляет все подписи (`sig-1…sig-3`) по порядку; REPL: `/provider` (оба доступны),
    `/list` — только Claude, `/provider ollama` → новая сессия, `/list` — только модели
    Ollama, `/resume` — сессия Claude с `claude-opus-5-5`. Проверка на живом Claude API
    (включая 400 `bound to a different conversation` и историю с инструментами без `tools`)
    остаётся за запуском `./gradlew :harness-adapter:anthropic:test -PincludeTags=live` с ключом.
11. ✅ **Документация.** ADR-006 (провайдеры в runtime, маршрутизация, SDK вместо Spring AI,
    новая сессия при смене); `docs/usage.md`, `docs/run.md`, справочник опций в README.
    *Итог и отличия от плана:* [ADR-006](adr/ADR-006-runtime-llm-providers.md) описывает
    провайдера как состояние runtime, SPI `LlmProviderAdapters` и маршрутизаторы, новую сессию
    при смене, SDK вместо Spring AI, недоступного провайдера без ключа и непрозрачное
    `providerState` для подписанного thinking (проверка префикса вместо особой компакции).
    README: раздел «Провайдеры», `--provider`, `/provider`, `list --provider`, переменные
    `ANTHROPIC_*` и `HARNESS_ANTHROPIC_*`, настройки только для Ollama помечены, live-тест Claude.
    `usage.md`: ключ в подготовке, раздел «Провайдер», `/think` у Claude, частые настройки и
    ошибки Claude. `run.md`: требования, `--provider`, пример `config.yml`, ошибки Claude.
    Сверх плана: `build.md` (модуль Anthropic больше не каркас, порог JaCoCo, live-тест с
    ключом), ссылки на ADR-006 в ADR-005 и `java-ai-harness.md`. Код не менялся.

## Решённые вопросы

- Серверные `fallbacks` не включаются; `effort` по умолчанию — `high`.
- Изменение `ChatMessage` и `JsonlLine` под состояние провайдера (задача 9) согласовано:
  правка слоя application допустима.
