# План: настраиваемые API-провайдеры (Claude, GPT, Gemini, Grok, Kimi и др.)

Архитектурные решения — [ADR-001](adr/ADR-001-architecture.md) и
[ADR-011](adr/ADR-011-custom-providers-and-secrets.md), native image —
[ADR-002](adr/ADR-002-native-image.md), модули провайдеров —
[ADR-005](adr/ADR-005-llm-adapter-modules.md), провайдеры в runtime —
[ADR-006](adr/ADR-006-runtime-llm-providers.md), протокол desktop —
[ADR-007](adr/ADR-007-desktop-stdio-json-rpc.md). Общие правила и Definition of Done — как в
[implementation-plan.md](implementation-plan.md). Выполненные задачи отмечаются ✅.

Этот план идёт **перед** [claude-code-plan.md](claude-code-plan.md): Claude Code CLI
подключается как ещё один вид провайдера на модели, которую вводит этот план.

## Цель

Пользователь сам добавляет провайдеров LLM в приложении — в desktop (Настройки → Провайдеры)
и в CLI (`harness providers add`): выбирает шаблон (Claude, OpenAI, Gemini, Grok, Kimi,
DeepSeek, Mistral, OpenRouter, Groq или «свой OpenAI-совместимый»), вводит API-ключ, при
необходимости адрес и модель по умолчанию, проверяет подключение и сразу переключается на него
без перезапуска. Ключ хранится внутри приложения в зашифрованном виде, не в `config.yml` и не в
переменных окружения. Можно завести несколько провайдеров одного вида (например, два ключа
OpenAI — личный и рабочий).

## Решения

| Вопрос | Решение | Почему |
|---|---|---|
| Вид и экземпляр | Разделить **вид** провайдера (`ProviderKind { OLLAMA, ANTHROPIC, OPENAI_COMPATIBLE }`, фиксируется при сборке — это код) и **экземпляр** (`ProviderId`, например `openai`, `grok-work` — данные, которые пользователь создаёт в runtime) | Native image фиксирует код, но не данные (ADR-002): новый экземпляр не требует пересборки, а новый протокол — требует, и это честно |
| Замена `LlmProvider` | `LlmProvider` уходит; в Command/Query, `ChatRequest`, `SessionInfo`, `ProviderState` идёт `ProviderId`; вид берётся из конфигурации экземпляра | Сессия и thinking-блоки привязаны к конкретному экземпляру (ключ и адрес), а не к протоколу |
| Старые сессии | В JSONL `"provider":"OLLAMA"` / `"ANTHROPIC"` читаются как `ollama` / `anthropic` | Сессии пользователей не ломаются |
| SPI | `LlmProviderAdapters` остаётся контрактом экземпляра; модуль провайдера даёт фабрику `LlmProviderFactory { kind(); create(ProviderDefinition, Secret) }`. `LlmProviderRegistry` держит экземпляры и пересобирает их при изменении конфигурации | Экземпляры появляются в runtime, бины Spring — нет: фабрика — бин, экземпляр — обычный объект |
| Протокол для GPT, Gemini, Grok, Kimi и др. | Один модуль `harness-adapter:openai` — **OpenAI-совместимый Chat Completions** (`POST {baseUrl}/chat/completions`, SSE, native tool calling) | Его поддерживают OpenAI, xAI, Moonshot, DeepSeek, Mistral, OpenRouter, Groq, Google (OpenAI-совместимый endpoint Gemini), vLLM, LM Studio: один адаптер закрывает почти всех |
| Клиент OpenAI-совместимых API | Официальный `com.openai:openai-java` с `baseUrl` экземпляра; spike в native image — шаг 2. Запасной вариант, если spike провалится, — свой клиент на `java.net.http` + Jackson | Тот же генератор и стек (OkHttp, Jackson 2), что у `anthropic-java` из ADR-006, — новых транзитивных зависимостей почти нет |
| Claude | Остаётся на нативном Messages API (`harness-adapter:anthropic`), но тоже как экземпляры из конфигурации | Adaptive thinking, подписи thinking-блоков и `effort` через OpenAI-совместимый слой не передать |
| Reasoning | `reasoning_content` в дельтах (DeepSeek, Kimi, Grok и др.) показывается как thinking; `reasoning_effort` отправляется, если модель отмечена в шаблоне как reasoning. Reasoning не возвращается провайдеру в истории | Нестандартные поля — через `_additionalProperties()` SDK; возврат reasoning в Chat Completions не нужен |
| Список моделей | `GET {baseUrl}/models`; если endpoint не отвечает — список `models` из конфигурации экземпляра | У части провайдеров `/models` нет или он неполный |
| Окно контекста | Поле модели из `/models`, если провайдер его отдаёт (`context_length`, `context_window`, `max_input_tokens`) → значение модели в конфигурации экземпляра → `fallbackContextLength` экземпляра | OpenAI-совместимый `/models` окно не стандартизирует |
| Шаблоны (presets) | Каталог в коде модуля `openai` и `anthropic`: вид, адрес, модель по умолчанию, ссылка на страницу ключей, особенности (reasoning, `max_completion_tokens` вместо `max_tokens`) | Пользователь вводит только ключ; адрес и модель можно поменять |
| Где хранится конфигурация | `~/.harness/providers.json` — всё, кроме секретов: id, шаблон и только изменённые пользователем значения (название, адрес, модель по умолчанию, модели и их окна, дополнительные заголовки); остальное и вид берутся из шаблона при чтении | Читается и CLI, и desktop (через backend); не смешивается с `config.yml`, который пишет пользователь |
| Где хранится ключ | Хранилище секретов `~/.harness/vault.json`: каждый ключ зашифрован AES-256-GCM. Мастер-ключ — в системном хранилище: macOS Keychain (`/usr/bin/security`), Windows Credential Manager и Linux Secret Service — позже. Без системного хранилища — файл `~/.harness/vault.key` с правами `0600` и предупреждением в `/providers` и в UI | Ключ нужен Java-backend и в CLI без desktop, поэтому Electron `safeStorage` не подходит; системное хранилище защищает мастер-ключ, а сами ключи остаются в одном переносимом файле |
| Утечки ключа | Ключ не попадает в `toString`, логи, сообщения об ошибках, ответы RPC (только `hasKey` и последние 4 символа), аргументы командной строки (`ps`). В CLI ключ вводится скрытым вводом или через `--api-key-stdin` | Ключ — секрет; NDJSON-лог desktop и `harness.log` его не видят |
| Переменные окружения | `ANTHROPIC_API_KEY`, `HARNESS_OLLAMA_BASE_URL` продолжают работать: из них строятся встроенные экземпляры `anthropic` и `ollama` с источником `env` (только чтение). Сохранённый экземпляр с тем же id имеет приоритет | Совместимость с текущими настройками и CI |
| Удаление экземпляра | Сессии экземпляра остаются и открываются на чтение; продолжить их можно после того, как экземпляр снова добавлен. Активный экземпляр удалить нельзя | Сессии не теряются из-за ошибочного удаления |
| Изменение без перезапуска | Сохранение, удаление и смена ключа пересобирают экземпляр в реестре; идущий ход дорабатывает на старом экземпляре | Desktop работает с одним долгоживущим backend (ADR-007) |

## Вне рамок

OpenAI Responses API и встроенные инструменты OpenAI (web search, code interpreter); нативный
Gemini API (`generateContent`, thought signatures), Bedrock, Vertex, Azure OpenAI с их
аутентификацией; OAuth-вход к провайдерам; синхронизация ключей между машинами; перенос
истории между провайдерами; мультимодальный ввод; учёт стоимости.

## Задачи

1. ✅ **ADR-011 «Настраиваемые провайдеры и хранение ключей».** Решения из таблицы выше:
   вид и экземпляр, фабрики, `providers.json`, хранилище секретов и угрозы, от которых оно
   защищает и от которых нет (процесс пользователя с доступом к Keychain), OpenAI-совместимый
   протокол. Обновить ссылки в ADR-006 («частично заменено ADR-011»).
   *Итог:* [ADR-011](adr/ADR-011-custom-providers-and-secrets.md) принят; раздел о клиенте
   OpenAI-совместимых API дополняется по итогам spike (шаг 2). В статусе ADR-006 — ссылка на
   ADR-011.
2. ✅ **Spike `openai-java` в native image.** Подключить SDK в `libs.versions.toml`; временный
   раннер в native-образе против WireMock: `models().list()`, SSE-стрим с текстом,
   `tool_calls` по частям и нестандартным `reasoning_content`, ошибки 401/404/429, свой
   `baseUrl` и дополнительные заголовки. Проверить, что AES-GCM (`javax.crypto`) и запуск
   `/usr/bin/security` работают в native. Замерить размер образа и старт. Раннер удалить; итог
   записать в ADR-011. Если SDK не проходит — переключиться на запасной клиент.
   *Итог:* `openai-java` 5.8.0 в каталоге версий (в модули подключится в шаге 7). Все проверки
   зелёные на JVM и в native, включая AES-GCM и Keychain через `/usr/bin/security`. Свой
   `reflect-config.json` SDK неполон (native падает на `putAdditionalProperty`) и раздувает образ
   на 114 МБ, поэтому шаг 7: исключить его через `--exclude-config` и положить в модуль
   `reachability-metadata.json` от tracing-агента на WireMock-тестах; так образ +9 МБ, старт не
   изменился. Kotlin всего приложения — 2.4.21. Подробности —
   [ADR-011](adr/ADR-011-custom-providers-and-secrets.md), раздел 4.
3. ✅ **Ядро: `ProviderId` вместо `LlmProvider`.** Чистый рефакторинг без нового поведения:
   `model/ProviderId` (value object, slug `[a-z0-9-]{1,32}`), `model/ProviderKind`;
   `LlmProvider` заменяется в `ChatRequest`, `SessionInfo`, `ProviderState`, `ProviderInfo` и
   во всех Command/Query; `ProviderInfo` получает `kind` и `displayName`. Встроенные
   экземпляры `ollama` и `anthropic` строятся как сейчас. JSONL читает старые значения
   `OLLAMA`/`ANTHROPIC`. CLI `--provider` и `/provider` принимают id. Тесты сервисов на фейках
   (AAA), миграционный тест чтения старой сессии.
   *Итог и отличия от плана:* `ProviderId` (record, slug, `of()` срезает пробелы и понижает
   регистр, константы `OLLAMA`/`ANTHROPIC`) и `ProviderKind { OLLAMA, ANTHROPIC }` —
   `OPENAI_COMPATIBLE` появится вместе со своим модулем в шаге 7. SPI `LlmProviderAdapters`
   получил `kind()` и `displayName()` (`Ollama`, `Claude API`), `ProviderInfo` и
   `ProviderSummaryResult` — `kind` и `displayName`; реестр и `/provider` упорядочены по виду,
   затем по id. Исключения провайдера (`LlmUnavailableException`, `LlmResponseException`,
   `ModelNotFoundException`, `ProviderUnavailableException`) несут вид, и тексты ошибок CLI и RPC
   выбираются по нему; у не настроенного провайдера вида нет — «Провайдер X недоступен: такой
   провайдер не настроен». Поэтому `SwitchModelService` и `ToggleThinkingService` получили
   `ProviderCatalogPort` (вид для `ModelNotFoundException`), а `ProviderCatalogPort` —
   `find(id)`. Все сравнения провайдеров через `==` заменены на `equals`. JSONL пишет id
   (`"provider":"anthropic"`) и читает старые `OLLAMA`/`ANTHROPIC`, в том числе в
   `providerState`. `harness.provider` — строка с проверкой формата при старте
   (`startProvider()`); `--provider` принимает любой корректный id (`ProviderIdConverter`),
   а существование проверяет переключение. Изменение протокола desktop: корректный, но
   неизвестный id в `provider.switch` и `session.start` теперь даёт `500003`
   (`ProviderUnavailableException`) вместо `-32602`; `-32602` остаётся для некорректного id.
   Проверки «это Ollama?» (`/ps`, `/stop`, пустой `/list`) сравнивают id со встроенным
   `ollama`: `RunningModelsPort` обслуживает только его. Тестов 719 (+14: `ProviderIdTest`,
   чтение сессии старой версии с `ANTHROPIC` и её `providerState`, не настроенный провайдер в
   CLI и RPC, вид в `ModelNotFoundException`); `clean check`, live (11 прошли, 4 Claude-теста
   пропущены без ключа), native smoke (11) зелёные. На native-бинарнике: `--provider OLLAMA`
   и `HARNESS_PROVIDER=Anthropic` принимаются, `--provider grok-work` — «такой провайдер не
   настроен», `--provider 'bad id'` — ошибка формата.
4. ✅ **Ядро: конфигурация провайдеров.** `model/ProviderDefinition` (id, название, вид,
   шаблон, адрес, модель по умолчанию, модели с окнами, заголовки, источник `stored`/`env`),
   `model/Secret` (обёртка без `toString`), `model/ProviderPreset`. Порты
   `ProviderDefinitionPort` (чтение и запись определений), `SecretStorePort` (get/put/delete по
   id), `ProviderPresetPort`. Use case'ы с Command/Query и MapStruct-мапперами:
   `ListProviderDefinitionsQuery`, `SaveProviderCommand` (создание и изменение, ключ
   необязателен при изменении), `DeleteProviderCommand`, `TestProviderCommand` (список моделей
   и короткий запрос), `ListProviderPresetsQuery`. Исключения `ProviderAlreadyExistsException`,
   `ProviderNotFoundException`, `ActiveProviderDeletionException`,
   `ProviderConnectionException` (диапазон `500xxx`). Unit-тесты на фейках.
   *Итог и отличия от плана:* модели `ProviderDefinition` (id, название, вид, шаблон, адрес
   `URI`, модель по умолчанию, `ProviderModel` с окном и отметкой reasoning, заголовки в порядке
   ввода, `fallbackContextLength`, источник `ProviderSource { STORED, ENVIRONMENT }`),
   `ProviderPreset` (адрес и модель могут отсутствовать — тогда их вводит пользователь;
   `keyRequired`, страница ключей, `maxCompletionTokens`, известные модели), `Secret` (не record:
   `toString` скрывает значение, `hint()` — последние 4 символа, только если ключ не короче 8) и
   `ProviderTestOutcome`. Порты: `ProviderDefinitionPort` (только сохранённые), `SecretStorePort`,
   `ProviderPresetPort`, а также новые `EnvironmentProvidersPort` (встроенные `env`-экземпляры и их
   ключи — реализуется в шаге 6) и `ProviderConnectionPort` (проверка ещё не сохранённой
   конфигурации, тоже шаг 6). Use case'ы: `ListProviderDefinitionsQuery`,
   `ListProviderPresetsQuery` (оба с фильтром по виду), `SaveProviderUseCase`
   (`SaveProviderCommand` с режимом `CREATE`/`UPDATE` и `ProviderDraft`), `DeleteProviderUseCase`,
   `TestProviderUseCase`; общие правила — `ProviderConfigurations`, маппер —
   `ProviderConfigurationMapper` (MapStruct; пустые поля черновика берутся из шаблона через
   `defaultExpression`). Правила: сохранённый экземпляр заменяет `env`-экземпляр с тем же id, а
   после его удаления `env`-экземпляр возвращается (`environmentRestored`); при изменении шаблон
   менять нельзя, без нового ключа остаётся сохранённый; ключ записывается до конфигурации;
   проверка без ключа берёт настроенный ключ того же id, только если совпадают вид и хост — ключ
   не уходит на чужой сервер. Пустые поля транспорт передаёт как `null`, пробельные значения ядро
   отвергает. Коды по диапазонам стандарта, а не все `500xxx`:
   `InvalidProviderDefinitionException` `200007` (с `Problem`: неизвестный или сменённый шаблон,
   название, адрес не http(s), модель, модели, заголовки, окно, нет ключа),
   `ProviderAlreadyExistsException` `200008`, новое `ReadOnlyProviderException` `200009`
   (изменение или удаление `env`-экземпляра), `ProviderNotFoundException` `300010`,
   `ActiveProviderDeletionException` `300011`, `ProviderConnectionException` `500004` (с
   `Reason`: недоступен, ключ отклонён, нет модели, прочая ошибка). Сервисы в Spring не
   подключены — у портов пока нет адаптеров (шаги 5–6). Тестов 763 (+44:
   `ProviderConfigurationServicesTest`, `SecretTest`); `clean check` зелёный.
   *Поправка после шага 5* (по ADR-011, раздел 5): хранятся не полные определения, а
   `ProviderSettings` — id, шаблон и только значения, отличные от шаблона (`ProviderDefinitionPort`
   работает с ними). `ProviderConfigurations.settings()` проверяет черновик и отбрасывает
   значения, равные шаблонным (`ProviderPreset.ownValuesOf`); `resolve()` дополняет настройки
   шаблоном, модели шаблона объединяются со своими (своя модель с тем же именем заменяет
   шаблонную). `ProviderDefinition` получил `settings` (у `env`-экземпляров `null`), а
   `ProviderDefinitionResult` — `overrides`: форма изменения начинается с них, чтобы сохранение
   без правок не копировало значения шаблона. Сохранённый экземпляр с неизвестным шаблоном в
   списке пропускается.
5. ✅ **Инфраструктура: хранение.** `out/provider/JsonProviderDefinitionAdapter`
   (`~/.harness/providers.json`, атомарная запись через временный файл, права `0600`),
   `out/secret/VaultSecretStoreAdapter` (AES-256-GCM, случайный nonce на запись, id провайдера
   как AAD), `out/secret/MacKeychainMasterKey` (`security add-generic-password` /
   `find-generic-password -w`, сервис `dev.localllm.harness`), `FileMasterKey` как запасной
   вариант. Тесты: шифрование и расшифровка, подмена файла (ошибка GCM-тега), права файла,
   отсутствие ключа в логах. Native hints для DTO файлов.
   *Итог и отличия от плана:* общий помощник `out/file/PrivateFiles` — атомарная запись
   (временный файл с правами `0600` и `ATOMIC_MOVE`), права `0600` на итоговый файл и
   межпроцессная блокировка `<файл>.lock`, как у `memory.jsonl`. `JsonProviderDefinitionAdapter`
   пишет `{"version": 1, "providers": [...]}` в порядке добавления; запись, которую нельзя
   прочитать (например, вида из более новой версии), пропускается с предупреждением, но остаётся
   в файле при следующих изменениях; файл, который не является JSON, читается как пустой, а
   изменение тогда падает и файл не перезаписывается. `VaultSecretStoreAdapter`: `vault.json`
   с записями `{nonce, ciphertext}` по id (Base64, порядок по id), AES-256-GCM в `VaultCipher`,
   AAD — `harness-vault-v1:<id>`; мастер-ключ читается только когда нужен ключ, создаётся с
   первым сохранённым ключом и не создаётся заново, если в хранилище уже есть ключи под старым;
   запись, которая не расшифровывается, даёт ошибку с id провайдера, а не «ключа нет». Мастер-ключ:
   порт инфраструктуры `MasterKeySource` с `MacKeychainMasterKey` (сервис
   `dev.localllm.harness`, аккаунт `vault-master-key`; запись через `security -i` со стандартного
   ввода, чтобы ключ не попал в аргументы процесса, и проверка обратным чтением) и
   `FileMasterKey` (`vault.key`, `0600`, предупреждение в логе). Выбор — новая настройка
   `harness.secrets.master-key: auto|keychain|file` (`HARNESS_MASTER_KEY_STORE`): `auto` берёт
   Keychain, если есть `/usr/bin/security`. DTO файлов и `HarnessProperties.Secrets` добавлены в
   native hints. Тесты: круговая запись, права, отсутствие временных файлов, повреждённый и
   неизвестный формат, новый nonce на запись, перенос записи к другому id и подмена шифртекста
   (ошибка GCM-тега), чужой мастер-ключ, потеря мастер-ключа, ключ не в файле и не в логах (для
   этого в тесты модуля подключён Log4j2 и `CapturedLogs`); проверка с настоящим Keychain
   включается `HARNESS_KEYCHAIN_TEST=true` и прошла. Тестов 789 (+26); `clean check` и native
   smoke (11) зелёные.
   *Поправка:* `providers.json` хранит `ProviderSettings` — без вида, пустые значения не
   пишутся, неизвестные поля игнорируются; запись без id или шаблона пропускается, но остаётся
   в файле. Тестов 793; `clean check` зелёный.
6. ✅ **Фабрики и динамический реестр.** SPI `LlmProviderFactory` в
   `harness-application/port/out`. `harness-adapter:ollama` и `harness-adapter:anthropic`
   переходят с одного бина-фасада на фабрику: настройки экземпляра приходят из
   `ProviderDefinition`, а не из `@ConfigurationProperties` (общие значения по умолчанию —
   остаются в свойствах модуля). `LlmProviderRegistry` собирает экземпляры из
   `providers.json` и встроенных `env`-экземпляров, пересобирает экземпляр при изменении и
   закрывает старый клиент после завершения его хода. ArchUnit: модули адаптеров по-прежнему
   видят только ядро. Live-тесты Ollama и Anthropic зелёные без изменений.
   *Итог и отличия от плана:* `LlmProviderFactory` даёт не только `create(definition,
   Optional<Secret>)`, но и шаблоны своего вида и `env`-экземпляр с ключом: через них
   инфраструктура реализует `ProviderPresetPort` (`ModuleProviderPresetAdapter`) и
   `EnvironmentProvidersPort` (`ModuleEnvironmentProvidersAdapter`), а свойства модулей остаются
   внутри модулей. `LlmProviderAdapters` стал `AutoCloseable` (закрытие по умолчанию — ничего).
   Пересборку запускает новый порт ядра `ProviderRegistryPort.reload(id)`: его вызывают
   `SaveProviderService` после сохранения и `DeleteProviderService` после удаления (если
   вернулся `env`-экземпляр с тем же id — встаёт он). Фабрики модулей — `LlmProviderFactories`
   (два модуля одного вида — ошибка старта). Шаблоны пока минимальные, каталог — шаг 8:
   `anthropic` (Claude API, ключ обязателен) и `ollama` (сервер Ollama без ключа, модель вводит
   пользователь). Anthropic: клиент, адаптеры и переводчик ошибок создаются на экземпляр;
   ключ, адрес и заголовки — из определения, `max-tokens`, `effort` и запасное окно — из
   `harness.anthropic.*`; бин `AnthropicClient` удалён; окно контекста — API → окно модели в
   определении → запасное окно экземпляра → свойство модуля. `env`-экземпляр `anthropic` есть,
   только если задан `ANTHROPIC_API_KEY`; без него `/provider anthropic` подсказывает задать
   ключ. Ollama: клиенты Spring AI на экземпляр собирает `OllamaClients` из тех же бинов и
   свойств, что автоконфигурация (`spring.ai.ollama.chat.*`, `init.*`, retry, обработчик
   ошибок); заголовки определения и ключ (как `Authorization: Bearer`, если своего
   `Authorization` нет) уходят во все запросы, включая `/api/ps`. `/ps` и `/stop`
   (`RunningModelsPort`) по-прежнему обслуживают локальный сервер `harness.ollama-base-url`.
   Реестр создаёт экземпляры лениво, при первом обращении (до него Keychain не читается),
   по виду и id; экземпляр, вид которого не обслуживает ни один модуль или который не удалось
   создать (например, не читается ключ), пропускается с предупреждением в логе без ключа.
   Каждый вызов идёт через «аренду» экземпляра: заменённый экземпляр закрывается после
   последнего хода на нём, отмена хода уходит именно ему. Для тестов и live-тестов —
   `LlmProviderRegistry.of(List)` с фиксированными экземплярами. Проверка подключения
   (`ProviderConnectionPort`) — `FactoryProviderConnectionAdapter`: временный экземпляр через
   фабрику, список моделей и короткий запрос к модели по умолчанию без инструментов и
   thinking, затем экземпляр закрывается; ошибки переводятся в `ProviderConnectionException`
   (`UNREACHABLE`, `CREDENTIALS_REJECTED`, `MODEL_NOT_FOUND`, `FAILED`). Use case'ы
   определений провайдеров подключены в Spring (`ProviderBeanConfig`); CLI и RPC — шаги 9–10.
   Тестов 825 (+32: `LlmProviderRegistryTest`, `FactoryProviderConnectionAdapterTest`,
   `ModuleProviderAdaptersTest`, `AnthropicProviderFactoryIT`, `OllamaProviderFactoryIT`, окна
   из определения в тестах бюджетов контекста, перезагрузка реестра в тестах сервисов);
   `clean check`, live (11 прошли, 4 Claude-теста пропущены без ключа), native smoke (11)
   зелёные. На native-бинарнике без ключа: `--provider anthropic` — «задайте
   ANTHROPIC_API_KEY», `--provider grok-work` — «такой провайдер не настроен».
7. ✅ **Модуль `harness-adapter:openai`.** Подключение `openai-java` и native-метаданные по итогу
   шага 2 (`--exclude-config` для файла SDK, свой `reachability-metadata.json`, native smoke с
   инструментами); `OpenAiCompatibleFactory`, чат со стримингом и native
   tool calling (сборка `tool_calls` по индексам, валидация JSON аргументов, как в
   `ToolInputValidator` Anthropic), `reasoning_content` → thinking, `reasoning_effort`,
   `max_completion_tokens`/`max_tokens` по шаблону, отмена хода, перевод ошибок (401 → «неверный
   ключ», 404 модели → `ModelNotFoundException`, 429 → понятное сообщение с повтором позже),
   каталог моделей и окно контекста по правилу из таблицы. Мапперы MapStruct. WireMock IT на
   SSE-записях; live IT с тегом `live-openai` (запускается при наличии ключа).
   *Итог и отличия от плана:* новый вид `ProviderKind.OPENAI_COMPATIBLE` и модуль
   `harness-adapter:openai` на `openai-java` 5.8.0. Фабрика — `OpenAiCompatibleFactory`;
   встроенного `env`-экземпляра у вида нет. Шаблон пока один — `openai-compatible` («свой
   OpenAI-совместимый»: адрес и модель вводит пользователь, ключ необязателен); каталог — шаг 8.
   Чат стримится через асинхронный клиент (отмена закрывает поток, как у Claude):
   `reasoning_content` или `reasoning` (OpenRouter, Ollama) — thinking, показывается только при
   включённом thinking и не возвращается в истории; `tool_calls` собираются по индексам
   (`ToolCallCollector`; имя, повторённое во фрагментах, не дублируется; нет id — генерируется)
   и проверяются по схеме, как у Claude: валидатор скопирован в модуль как
   `ToolArgumentsValidator` — модули адаптеров не видят друг друга, а одинаковое имя бина
   конфликтовало бы. `finish_reason`: `length` — `INTERRUPTED` без вызовов, `content_filter` и
   ответ из одного `refusal` — `LlmResponseException`; без `finish_reason` — `INTERRUPTED`,
   пустой поток — ошибка. Нечитаемый вызов (`parse_error`) не отправляется, его результат идёт
   сообщением пользователя. `reasoning_effort` (`harness.openai.reasoning-effort`, `medium`)
   получают модели, отмеченные в определении как reasoning, они же получают `THINKING` в
   `/model`. Предел ответа `harness.openai.max-tokens` по умолчанию `0` — не отправляется,
   потому что предел выше лимита модели часть API отвергает; если задан, имя поля
   (`max_tokens` или `max_completion_tokens`) берётся из шаблона, а `max_tokens` уходит
   обычным полем тела: SDK помечает его устаревшим. Ошибки (`OpenAiErrorTranslator`): 401 —
   `CREDENTIALS_REJECTED`, 404 — `ModelNotFoundException`, только если API говорит о модели
   (`model_not_found` или сообщение о модели), иначе — подсказка проверить адрес; 429 — «rate
   limit … retry later»; сеть — `LlmUnavailableException`. Каталог: `GET /models`; если список не
   читается не из-за ключа или сети — модели определения и модель по умолчанию; модель из
   определения находится, даже если API её не перечисляет. Окно: поле `/models` → окно модели в
   определении → `fallbackContextLength` экземпляра → `harness.openai.fallback-context-length`.
   Ключ и заголовки — только из определения (`OPENAI_API_KEY` окружения не читается); без ключа
   отправляется `Bearer none`. Тексты ошибок CLI и RPC для нового вида называют экземпляр по id;
   `describe` обработчиков провайдера разбит на методы (PMD). Native: сборка исключает
   `reflect-config.json` SDK (`--exclude-config` в `harness-bootstrap`), модуль несёт
   `reachability-metadata.json` (181 запись, из них 149 `com.openai`, плюс Kotlin и Jackson 2),
   собранный tracing-агентом: `./gradlew :harness-adapter:openai:test -PnativeAgent`, отбор
   описан в `build.gradle.kts` модуля. Тег `live-openai` исключён из обычных прогонов, как
   `live`. Тестов 888 (+63: `OpenAiChatAdapterIT` 25, `OpenAiCompatibleFactoryIT`,
   `OpenAiModelCatalogAdapterIT`, `OpenAiContextBudgetAdapterIT`, мапперы, `ToolCallCollector`,
   `ToolArgumentsValidator`, тексты ошибок CLI); `clean check` зелёный. `live-openai` (3) прошёл
   против OpenAI-совместимого API локальной Ollama (`qwen3.5:27b`, `/v1`), включая вызов
   инструмента и ответ по его результату; с ключом OpenAI не запускался. Live (11 прошли) и Claude live с ключом (`AnthropicLiveIT`, 4) зелёные; native-бинарник
   с `openai-java` против Claude API: ответ в режиме chat и ход агента с `read_file` без ошибок
   reflection. Native smoke
   (12, новый — агентный ход через сохранённый OpenAI-совместимый провайдер: reasoning, два
   `tool_calls` вперемешку, встроенный и MCP-инструмент) зелёный; образ 228,8 МБ (+9 МБ, как в
   spike), старт `--version` — в пределах секунды.
8. ✅ **Шаблоны провайдеров.** Каталог: Claude (Anthropic API), OpenAI, Google Gemini
   (OpenAI-совместимый endpoint), xAI Grok, Moonshot Kimi, DeepSeek, Mistral, OpenRouter,
   Groq, «Свой OpenAI-совместимый» (адрес обязателен). Для каждого — адрес, модель по
   умолчанию, отметка reasoning, известные окна, ссылка на страницу ключей. Адреса и модели
   сверить с документацией провайдеров на момент шага. Ручная проверка с реальными ключами для
   тех провайдеров, ключи от которых есть у владельца проекта; остальные — WireMock.

   *Итог и отличия от плана:* адреса, модели, окна и страницы ключей сверены с документацией
   провайдеров 19.12.2026 (в README — таблица шаблонов). Шаблоны OpenAI-совместимого вида —
   `OpenAiPresets` в модуле: кроме полей `ProviderPreset` они держат отличия API, которые ядру
   не нужны: возврат reasoning, поддержку `stream_options` и допустимые `reasoning_effort`
   (настроенное значение сводится к ближайшему допустимому). Сверка нашла то, чего план не
   предусматривал:
   - DeepSeek и Kimi с инструментами отвечают 400 без прежнего `reasoning_content` в истории.
     Решение ADR-011 «reasoning не возвращается» поправлено: для этих шаблонов reasoning
     ответа хранится в `ProviderState` и уходит обратно; ответу другого провайдера достаётся
     пустая строка.
   - Mistral при reasoning присылает `content` списком частей `thinking`/`text`; адаптер их
     разбирает. `stream_options` Mistral не документирует, поэтому не отправляется.
   - xAI сменил адрес на `api.grok.com`; Kimi переехал на `platform.kimi.ai`.
   - Модели OpenAI, которые вызывают инструменты только через Responses API (`gpt-6.1-terra`,
     `gpt-6-luna`), в шаблон не включены; для `gpt-6.3-astra` и `gpt-6.2-sol` такого
     ограничения в документации нет, но на реальном ключе это не проверено.
   - Шаблон Claude получил список моделей и новую страницу ключей
     (`platform.claude.com/keys/api-keys`).
   С реальным ключом проверен только Claude (`AnthropicLiveIT`, 4 зелёных); остальные шаблоны —
   WireMock-тестами поведения их API. `clean check` — 902 теста, native smoke — 12 из 12.

9. ✅ **CLI.** Подкоманды `harness providers list|add|edit|remove|test` (picocli): `add` спрашивает
   шаблон, ключ — скрытым вводом JLine, или `--api-key-stdin`; ключ в аргументах не
   принимается. REPL: `/providers` (таблица: id, вид, модель, ключ `••••1234`, источник,
   доступность), `/provider <id>`; автодополнение id. Обработчики ошибок в `in/cli/handlers/`.

   *Итог и отличия от плана:* `harness providers` без подкоманды показывает список;
   `list|add|edit|remove|test` — бины picocli, вложенные через `HarnessSubcommand.subcommands()`,
   общие опции — mixin `ProviderOptions` (`--name`, `--base-url`, `--model`,
   `--context MODEL=TOKENS`, `--reasoning MODEL`, `--header`, `--remove-header`,
   `--fallback-context-length`, `--api-key-stdin`). `add` без `--preset` на терминале
   показывает пронумерованные шаблоны и спрашивает номер или имя, затем id, адрес и модель, если
   шаблон их не задаёт, и ключ — JLine без эха (не маской), со ссылкой на страницу ключей; без
   терминала печатает шаблоны и требует `--preset`. Ключ меняет `edit --set-key` или
   `--api-key-stdin`. `remove` спрашивает подтверждение (`-y` — без него) и не удаляет стартовый
   провайдер. `test` проверяет конфигурацию с сохранённым ключом; провайдеру окружения берётся
   шаблон его вида. REPL: `/providers` (та же таблица, ключ `••••1234`), Tab дополняет id в
   `/provider`. Обработчики: `ProviderConfigErrorHandler`, `ProviderConnectionErrorHandler`,
   `InputErrorHandler`. Native smoke проверяет `add → list → test → remove` с ключом через stdin.
10. ✅ **RPC.** Методы `provider.definitions.list`, `provider.presets.list`, `provider.save`,
    `provider.delete`, `provider.test`; уведомление `provider.changed`. DTO в `in/rpc/dto/`
    (ключ только во входном `provider.save`, в ответах — `hasKey`, `keyHint`), мапперы
    MapStruct, обработчики в `in/rpc/handlers/`. NDJSON-лог desktop маскирует параметр ключа.
    `protocol.ts` обновлён; IT `ServeStdioIT` на полный цикл добавления провайдера.

    *Итог и отличия от плана:* методы — по классу на метод в `in/rpc/method/`, DTO в
    `in/rpc/dto/`, маппер `RpcProviderMapper` (MapStruct, отдельно от разросшегося `RpcMapper`),
    обработчики `RpcProviderConfigErrorHandler` и `RpcProviderConnectionErrorHandler`. Ключ есть
    только в `ProviderDraftDto.apiKey` (`provider.save` и `provider.test`, пустой — сохранённый),
    а `toString()` черновика его маскирует. `provider.changed {provider, action}` уходит после
    `save` и `delete`. Протокол стал 2.1: новые методы и `kind`, `displayName` в
    `ProviderSummary`; `Provider` в `protocol.ts` — строка (id). Desktop пишет в лог только
    строки от harness, их пропускает `redactSecrets` (маска `apiKey`, в том числе обрезанного).
    Полный цикл (presets → test → save → list → повторный save `200008` → delete, уведомления,
    отсутствие ключа в выводе и в `providers.json`) проверяет отдельный `ServeProvidersIT`:
    он шлёт запросы по одному, потому что сервер исполняет их параллельно. Список провайдеров
    в настройках desktop (`startupProvider`, `/provider` в композере) остаётся на шаг 11.
    Новые DTO добавлены в `NativeHintsConfig`; native smoke проверяет `serve` с
    `provider.presets.list → save → definitions.list → delete` (14 из 14).
11. ✅ **Desktop: вкладка «Провайдеры».** В `SettingsDialog` — вкладка со списком экземпляров
    (статус, модель, источник), «Добавить»: выбор шаблона → форма (название, ключ с маской,
    адрес, модель по умолчанию, дополнительные поля в «Расширенных») → «Проверить
    подключение» → «Сохранить». Изменение, удаление через `ConfirmDialog`, `env`-экземпляры
    только для чтения. Выбор провайдера в «Общих» и `ProviderStatus` показывают экземпляры.
    Unit-тесты store и e2e-сценарий добавления провайдера против WireMock.

    *Итог и отличия от плана:* вкладка `settings/ProvidersSettings.tsx` — список (статус,
    модель, вид, источник, `••••hint`), выбор шаблона, форма (идентификатор, название, ключ
    `type=password` с подсказкой сохранённого, адрес, модель; в «Расширенных» — модели строками
    `имя [контекст] [reasoning]`, заголовки `Имя: значение`, контекст по умолчанию), «Проверить
    подключение», «Сохранить»; `env`-провайдеры помечены «только чтение». Store
    `store/providers.ts` обновляет список и `workspace.providers` после `save`/`delete` и по
    `provider.changed`; удаление идёт через общий `ConfirmDialog` (новый
    `workspace.requestConfirm`). Разбор формы — чистые функции `lib/providers.ts`. «Провайдер при
    запуске», композер, `ProviderStatus` и `/provider` берут провайдеров из `provider.list`
    (название + id), `startupProvider` в prefs — любой допустимый id. e2e вместо WireMock
    использует Node-фейк `e2e/fake-openai.ts` (как `fake-ollama.ts`): добавить DeepSeek с
    адресом фейка → проверить → сохранить → `/provider work` → ответ; ключ уходит только в
    `Authorization` и не попадает в `providers.json`. e2e запускает harness с
    `HARNESS_MASTER_KEY_STORE=file`, чтобы не трогать Keychain. Удаление проверяют модульные
    тесты store. Уже падавший до шага e2e про skills (`/review src/main` находит 3 элемента) не
    трогался.
12. ✅ **Документация и приёмка.** `usage.md`, `run.md`, `desktop.md`, README, PDF-руководства
    (`docs/manuals`); строка M8 в `implementation-plan.md`. Definition of Done: `clean check`,
    live, native smoke, ручной сценарий в CLI и desktop: добавить OpenAI-совместимый провайдер,
    проверить, поговорить с инструментами, перезапустить приложение, продолжить сессию.

    *Итог и отличия от плана:* `usage.md` (раздел «Свои провайдеры», ошибки), `run.md`
    (`--provider <id>`, `providers.json`, `vault.json`, `vault.key`, `HARNESS_MASTER_KEY_STORE`),
    `desktop.md` (раздел «Провайдеры»), README (возможности, конфигурация), PDF-руководства:
    глава о провайдерах в CLI (настоящие записи `harness providers add/test/list`) и
    подраздел в desktop (два скриншота); демо-модель отвечает и по OpenAI-совместимому `/v1`.
    M8 отмечен в `implementation-plan.md`. Ручной сценарий шёл на локальной Ollama через `/v1`
    (`qwen3.5:27b`), потому что ключей OpenAI-совместимых провайдеров нет; в desktop он
    выполнен скриптом Playwright против настоящей модели. Приёмка нашла и исправила:
    в native image не хватало reflection для моделей OpenAI SDK (`CompletionUsage` с деталями
    токенов, сериализация текста ответа ассистента при `--resume`) — `OpenAiNativeHints`
    регистрирует пакеты chat completions, completions, models и core целиком, native smoke
    проверяет usage с деталями и продолжение сессии; после «Сохранить» в форме провайдера
    `Esc` не закрывал настройки (фокус уходил со страницы) — `Esc` теперь слушается на уровне
    окна; значок сессии в сайдбаре показывал «A» для любого провайдера, кроме Ollama, — теперь
    первую букву id. Заодно исправлен старый e2e про skills (strict mode). Итог: `clean check`
    949 тестов; live — Ollama, Claude 4/4, OpenAI-совместимый через Ollama 3/3; native smoke
    14/14; e2e 12/12; desktop 261 модульный тест.
