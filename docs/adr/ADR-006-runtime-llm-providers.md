# ADR-006. Провайдеры LLM с выбором в runtime

- **Статус:** принято; частично заменено [ADR-011](ADR-011-custom-providers-and-secrets.md)
  (провайдер — экземпляр `ProviderId` с видом `ProviderKind` вместо `LlmProvider`, ключи в
  хранилище приложения)
- **Дата:** 2026-12-02
- **Контекст:** ADR-001, ADR-002, ADR-005, [provider-plan.md](../provider-plan.md)

## Контекст

Harness работал с одним провайдером — Ollama. Добавляется Claude API (Anthropic), и
пользователь должен переключаться между провайдерами в консоли, не пересобирая бинарник.
Ограничения:

- Spring AOT вычисляет условия бинов (`@ConditionalOnProperty` и т. п.) при сборке native
  image (ADR-002): бин, выключенный свойством при сборке, в бинарнике не появится;
- модели и их окна контекста у провайдеров разные (64K у локальной модели против 1M у Claude);
- Claude возвращает thinking-блоки с подписью, которые API требует вернуть в агентном цикле
  без изменений, а `ChatMessage` и JSONL-сессии их не хранили.

## Решения

### 1. Провайдер — состояние runtime, а не условие бина

Оба провайдера собираются в бинарник всегда. Перечисление `LlmProvider { OLLAMA, ANTHROPIC }`
лежит в `harness-application/model`: набор провайдеров фиксируется при сборке, `switch` по нему
исчерпывающий. Активный провайдер хранит `ReplSession`; стартовый задаётся `--provider`,
`HARNESS_PROVIDER` (`harness.provider`, по умолчанию `ollama`), меняется командой `/provider`.

Провайдер передаётся явно рядом с моделью: в Command/Query (`SendMessageCommand`,
`RunAgentTurnCommand`, `SwitchModelCommand`, `ListModelsCriteria`, `ContextUsageCriteria` и др.)
и в `ChatRequest`. Скрытого глобального «текущего провайдера» в портах нет, ядро тестируется на
фейках. Сессия (`SessionInfo`, meta-строка JSONL) помнит своего провайдера; старые файлы без
поля читаются как `OLLAMA`.

### 2. SPI провайдера в ядре, маршрутизаторы в инфраструктуре

```text
ядро:            ChatModelPort, ModelCatalogPort, ContextBudgetPort, ProviderCatalogPort
                      ▲ (по одному бину — маршрутизатор)
infrastructure:  out/routing/Routing*Adapter, ProviderCatalogAdapter, LlmProviderRegistry
                      │ List<LlmProviderAdapters>
ядро (SPI):      port/out/LlmProviderAdapters
                      ▲
adapter:         OllamaProviderAdapters, AnthropicProviderAdapters
```

`LlmProviderAdapters` — плоский интерфейс в `harness-application/port/out`: `provider`,
`isAvailable`, `defaultModel`, `stream`, `cancelActive`, `listModels`, `findModel`,
`contextLength`. Его реализует фасад каждого модуля `harness-adapter:<провайдер>`; конкретные
адаптеры провайдера порты ядра не реализуют. Маршрутизаторы выбирают фасад по провайдеру из
запроса, `cancelActive` уходит провайдеру текущего стрима. `LlmProviderRegistry` падает при
старте, если два модуля объявляют одного провайдера, а для провайдера без модуля или
недоступного бросает `ProviderUnavailableException`. SPI в ядре, потому что модули адаптеров
видят только ядро (ADR-005).

`RunningModelsPort` (`/ps`, `harness ps`) остаётся только у Ollama: модели Claude работают на
стороне API.

### 3. Смена провайдера — всегда новая сессия

`/provider <имя>` проверяет доступность (`SwitchProviderUseCase`), начинает новую сессию и
берёт модель по умолчанию нового провайдера. История между провайдерами не переносится:
подписанные thinking-блоки Claude не переносимы, окна контекста несопоставимы. Предыдущая
сессия продолжается через `/resume`, который восстанавливает её провайдера и модель; если
провайдер недоступен, текущая сессия не меняется.

### 4. Claude — через официальный Anthropic Java SDK

`com.anthropic:anthropic-java`, а не Spring AI: нужны adaptive thinking, `effort`, типизированные
ошибки и новые поля API без ожидания Spring AI. SDK живёт только в `harness-adapter:anthropic`
вместе со своим стеком (Jackson 2, Kotlin, OkHttp, ADR-005); код модуля работает с JSON через
Jackson 3. Стрим читается асинхронным клиентом SDK, поэтому отмена срабатывает сразу, даже до
заголовков ответа. Thinking всегда `adaptive` (у Opus 5.5 его нельзя выключить), `/think`
переключает `display` между `summarized` и `omitted`; глубину задаёт `effort` (по умолчанию
`high`). Серверные `fallbacks` не включаются, `stop_reason: refusal` возвращается ошибкой.

### 5. Нет ключа — провайдер недоступен, а не отсутствует

Бины Claude создаются всегда. Пустой `ANTHROPIC_API_KEY` делает провайдера недоступным:
`/provider` показывает его со статусом «недоступен», `/provider anthropic`, `--provider
anthropic` и `/resume` сессии Claude дают `ProviderUnavailableException` с причиной
(`NOT_CONFIGURED`, `CREDENTIALS_REJECTED` после 401). Ключ не попадает ни в логи, ни в
`toString()` настроек, ни в сообщения об ошибках.

Ошибки провайдера (`LlmUnavailableException`, `LlmResponseException`, `ModelNotFoundException`)
несут `LlmProvider`, и CLI называет того, кто ошибся: «Ollama недоступна…» или «Claude API
недоступен…».

### 6. Непрозрачное состояние провайдера в истории

`ChatMessage` и `ChatCompletion` получили поле `providerState` (`ProviderState(provider,
data)`), JSONL — `providerState` в строке сообщения. Ядро его не читает, только хранит и
передаёт обратно. Адаптер Claude кладёт туда все блоки ответа по порядку (thinking с подписью,
`redacted_thinking`, text, `tool_use`) и SHA-256 префикса запроса (`system`, `tools`, сообщения
до ответа). При следующем запросе thinking отправляется, только если префикс не изменился;
иначе — после компакции, смены `/mode` или подключения MCP-серверов — thinking опускается, текст
и вызовы инструментов остаются. Отдельной компакции для Claude не понадобилось.

## Рассмотренные альтернативы

| Вариант | Почему нет |
|---|---|
| `@ConditionalOnProperty` по провайдеру | В native image условие вычислено при сборке — смена провайдера потребовала бы пересборки |
| Текущий провайдер как общий бин-синглтон, читаемый адаптерами | Скрытое состояние в портах; `/resume` и фоновые запросы (компакция) могут уйти не тому провайдеру |
| Порт `ChatModelPort` с параметром провайдера, реализуемый каждым модулем | Несколько бинов одного порта; выбор переезжает в каждый use case |
| Spring AI для Claude | Отстаёт от API: нет adaptive thinking, `effort`, типизированных ошибок |
| Перенос истории при смене провайдера | Подписи thinking не переносимы, окно нового провайдера может не вместить историю |
| Хранить thinking-блоки полями ядра | Ядро узнаёт о формате одного провайдера; непрозрачное поле дешевле |

## Последствия

- Новый провайдер — значение `LlmProvider`, модуль `harness-adapter:<провайдер>` с фасадом
  `LlmProviderAdapters` и обработка в `switch` CLI (тексты ошибок, имена).
- `/list`, `/model`, `/context`, `harness list` работают с моделями активного провайдера;
  `/ps` и `harness ps` — только Ollama.
- Сессии старых версий читаются как сессии Ollama; новые файлы несут поле `provider`.
- Настройки Ollama (`harness.model`, `harness.ollama-base-url`) не переименованы, Claude
  настраивается префиксом `harness.anthropic` и переменными `ANTHROPIC_*`, `HARNESS_ANTHROPIC_*`.
- Проверка на живом Claude API — `AnthropicLiveIT` (тег `live`, только с `ANTHROPIC_API_KEY`).
