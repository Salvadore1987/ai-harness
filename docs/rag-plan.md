# План: база знаний (RAG) с выгрузкой в другие системы

Архитектурные решения — [ADR-012](adr/ADR-012-knowledge-base-rag.md); основа — [ADR-001](adr/ADR-001-architecture.md),
native image — [ADR-002](adr/ADR-002-native-image.md), модули провайдеров —
[ADR-005](adr/ADR-005-llm-adapter-modules.md), протокол desktop —
[ADR-007](adr/ADR-007-desktop-stdio-json-rpc.md), память — [ADR-008](adr/ADR-008-long-term-memory.md),
правила и skills — [ADR-010](adr/ADR-010-project-rules-and-skills.md). Общие правила и Definition of
Done — как в [implementation-plan.md](implementation-plan.md). Выполненные задачи отмечаются ✅.

План не зависит от [custom-providers-plan.md](custom-providers-plan.md): эмбеддинги идут через
отдельный `EmbeddingPort`, а не через экземпляры провайдеров. Если шаг 6 того плана (фабрики)
сделан раньше, реализация `EmbeddingPort` в `harness-adapter:ollama` берёт адрес из экземпляра
`ollama`.

## Цель

Пользователь собирает **базу знаний** из папок, файлов и сохранённых разговоров, а модель
находит в ней нужное по смыслу и отвечает со ссылками на источники — в CLI и desktop, в чате и
в проекте, полностью локально. Коллекцию можно выгрузить в обменном формате (ZIP с JSONL и NumPy
или один JSONL) и загрузить в Qdrant, Chroma, pgvector, LangChain, LlamaIndex или в другой
harness.

## Решения

| Вопрос | Решение | Почему |
|---|---|---|
| Единица базы знаний | Коллекция: имя, область `global`/`project`, источники, модель эмбеддингов | Те же области, что у памяти: код одного проекта не протекает в другие |
| Хранилище векторов | Свой файловый индекс: `chunks.jsonl` + `vectors.f32` (mmap), полный перебор, за `VectorIndexPort` | До ≈ 100 тыс. фрагментов поиск занимает миллисекунды; без JNI и тяжёлых зависимостей в native image |
| Эмбеддинги | `EmbeddingPort`, реализация — Ollama (`OllamaEmbeddingModel` Spring AI), модель — по итогам spike (`qwen3-embedding:0.6b` или `nomic-embed-text`) | Тот же Ollama, что у чата; многоязычная модель нужна для русских текстов |
| Как модель ищет | Инструмент `knowledge_search` в `chat` и `agent`; для моделей без инструментов — автоподстановка раздела `# Knowledge` | Модель с инструментами ищет, только когда нужно; без инструментов RAG всё равно работает |
| Разговоры | «Добавить в базу знаний» в меню сессии, коллекция «Сохранённые разговоры» | Содержимое разговора не подходит для памяти (ADR-008), но его полезно находить |
| Выгрузка | `bundle` (ZIP: `manifest.json`, `chunks.jsonl`, `vectors.npy`, `README.md`) и `jsonl` (вектор в строке); `--no-vectors` | Текст переносим всегда, векторы — только с той же моделью; описание модели в манифесте делает это проверяемым |
| Загрузка | `knowledge.import`: та же модель — векторы как есть, другая — переэмбеддинг | Перенос между машинами и восстановление из резервной копии |
| Секреты | Исключаются при индексации (`.env*`, ключи, `credentials`), выгрузка предупреждает, что содержит текст | Выгрузка уходит за пределы harness |

## Вне рамок

PDF, DOCX и изображения (нужны PDFBox/Tika и OCR в native image — отдельное решение); ANN-индекс
(HNSW) и коллекции больше ≈ 100 тыс. фрагментов; эмбеддинги через облачные API (после
[custom-providers-plan.md](custom-providers-plan.md)); реранкинг отдельной моделью; гибридный
поиск BM25 + векторы; синхронизация коллекций между машинами (только выгрузка и загрузка);
автоматическое слежение за файлами (индексация по команде и при открытии сессии проекта).

## Задачи

1. ✅ **ADR-012 «База знаний (RAG)».** Решения из таблицы выше: коллекции и области, файловый
   индекс, `EmbeddingPort`, нарезка, `knowledge_search` и автоподстановка, переключатели,
   форматы выгрузки и ограничения переноса векторов, коды ошибок.
   *Итог:* [ADR-012](adr/ADR-012-knowledge-base-rag.md) в статусе «предложено»; принимается
   после spike (шаг 2), раздел об эмбеддингах дополняется его итогами. В
   [java-ai-harness.md](java-ai-harness.md) пункт «Отложено: RAG по коду» ссылается на этот план.
2. ✅ **Spike эмбеддингов и перебора в native image.** Временный раннер: `OllamaEmbeddingModel`
   против живого Ollama с `qwen3-embedding:0.6b` и `nomic-embed-text` — скорость пачками по 16,
   32, 64 фрагмента, размерность, нужные префиксы; качество на 30 парах «вопрос — фрагмент» из
   `docs/` этого репозитория (русский и английский, recall@5). Перебор по `MappedByteBuffer` на
   20 и 100 тыс. векторов, запись `vectors.npy` и чтение его `numpy.load`. Всё — в native
   image. Раннер удалить; модель по умолчанию, размер пачки и замеры записать в ADR-012, перевести
   его в «принято».
   *Итог:* модель по умолчанию — `qwen3-embedding:0.6b` без инструкции запроса (recall@5 0,57,
   MRR 0,50 на 30 вопросах; `bge-m3` близка, `nomic-embed-text` слаба на русском,
   `qwen3-embedding:8b` — 2 фрагмента/с). Размер пачки на скорость не влияет, по умолчанию 32;
   индексация ≈ 27 фрагментов/с. Перебор — ≈ 16 мс на 20 тыс. и ≈ 80 мс на 100 тыс. векторов.
   В native всё работает без новых hints, `vectors.npy` читается `numpy.load`. Замеры — в
   [ADR-012](adr/ADR-012-knowledge-base-rag.md), раздел 3; ADR принят. Раннер удалён.
3. ✅ **Ядро: модель и порты.** `model/KnowledgeCollection` (id UUIDv7, имя-slug, область, `cwd`,
   источники, `EmbeddingProfile`, параметры нарезки, `enabled`), `model/KnowledgeChunk`,
   `model/KnowledgeSource` (папка, файл, сессия), `model/SearchHit`. Порты `EmbeddingPort`,
   `VectorIndexPort`, `DocumentSourcePort`, `KnowledgeCatalogPort` (манифесты),
   `KnowledgeSettingsPort`. `TextChunker` (Markdown по заголовкам, текст и код окнами строк с
   перекрытием) и `KnowledgeCatalog` (видимость коллекций для сессии, как `MemoryCatalog`).
   Исключения ADR-012, п. 9. Unit-тесты нарезки и видимости на фейках (AAA).
   *Итог:* модель — `KnowledgeCollection`, `KnowledgeCollectionId`, `KnowledgeScope`,
   `KnowledgeSource` (+ `KnowledgeSourceKind`), `EmbeddingProfile`, `ChunkingPolicy` (1500/200),
   `KnowledgeChunk`, `SearchHit`, `SourceDocument` (путь + sha256 до чтения). Поле `cwd` названо
   `project`, как у `MemoryEntry`. `EmbeddingPort.profile()` вместо `model()`/`dimensions()`:
   несовпадение модели — неравенство профилей. Коды исключений сдвинуты на `200010`–`200014`,
   `300012`–`300013` (прежние заняты провайдерами), ADR-012 п. 9 исправлен. Слишком длинная
   строка (минифицированный JSON) режется на части по размеру фрагмента.
4. ✅ **Инфраструктура: файловый индекс.** `out/knowledge/FileVectorIndexAdapter`: `manifest.json`,
   `files.jsonl`, `chunks.jsonl` с надгробиями, `vectors.f32` (нормированные float32, mmap),
   блокировка `.lock`, атомарное уплотнение, поиск перебором с top-k. DTO строк — records,
   маппинг MapStruct. Тесты: запись и поиск, надгробия и уплотнение, повреждённая строка,
   одновременная запись из двух процессов, порядок ординалов после уплотнения.
   *Итог:* `FileVectorIndexAdapter` (`VectorIndexPort`) и `FileKnowledgeCatalogAdapter`
   (`KnowledgeCatalogPort`, `manifest.json` с атомарной записью) в `out/knowledge`, DTO
   `JsonlChunkLine`, `JsonlFileLine`, `KnowledgeManifest`, маппер `KnowledgeFileMapper`. Надгробия
   — в `files.jsonl` (уровень файла), а не в `chunks.jsonl`: фрагмент жив, пока его ординал
   указан в строке файла; ADR-012 п. 2 исправлен. Уплотнение — через файлы `*.compact` и маркер
   `compact.done`, оборванное уплотнение доделывается при следующем обращении. Счётчики в
   манифест не пишутся (считаются из индекса). Поиск читает весь `chunks.jsonl` ради текста
   top-k — пометка `shortcut:` в коде. Одновременная запись проверена вторым процессом JVM.
5. ✅ **Эмбеддинги в `harness-adapter:ollama`.** `OllamaEmbeddingAdapter implements EmbeddingPort`:
   пачки, префиксы и инструкции из `EmbeddingProfile`, нормировка, отмена, 404 модели →
   `EmbeddingModelNotFoundException` с подсказкой `ollama pull`. Свойства
   `harness.knowledge.embedding-model`, `batch-size`. ArchUnit: модуль по-прежнему видит только
   ядро. WireMock IT и live IT с тегом `live`.
   *Итог:* `OllamaEmbeddingAdapter` — бин в `OllamaConfig` поверх `OllamaEmbeddingModel` с адресом
   `harness.ollama-base-url`. Свойства `harness.knowledge.embedding-model`, `batch-size`,
   `document-prefix`, `query-instruction` (`OllamaProperties.Knowledge`, по умолчанию
   `qwen3-embedding:0.6b`, 32, пусто). Размерность узнаётся из первого ответа модели (`profile()`
   до первого эмбеддинга шлёт пробный текст). Отмена — прерывание потока: перед следующей пачкой
   бросается `CancellationException`. Нулевой вектор не нормируется. WireMock IT
   `OllamaEmbeddingAdapterIT` и live-тест в `OllamaLiveIT`.
6. ✅ **Источники и индексация.** `out/knowledge/FileDocumentSourceAdapter`: обход папки,
   `.gitignore` и `.harnessignore`, постоянные исключения и маски секретов, текстовые
   расширения, лимит размера, определение бинарных файлов. Источник «сессия» читает
   `SessionTranscriptPort` (вопрос — ответ, без рассуждений и инструментов). Сценарии
   `CreateCollectionUseCase`, `UpdateCollectionUseCase`, `DeleteCollectionUseCase`,
   `IndexCollectionUseCase` (инкрементально по sha256, прогресс через порт, отмена, пауза, пока
   идёт ход), `ListCollectionsQuery`, `AddSessionToKnowledgeUseCase`; Command/Query и мапперы
   MapStruct. Тесты на временных папках: изменённый, новый и удалённый файл, `.gitignore`,
   `.env` не индексируется.
   *Итог:* `FileDocumentSourceAdapter` (+ `IgnoreRules`: комментарии, `!`, `/` в конце и в начале,
   `*`, `?`, `[…]`, `**`; правила подпапок; правила выше корня источника не читаются), лимит
   `harness.knowledge.max-file-bytes`, бинарный файл — нулевой байт в первых 8000. Маска `id_*`
   сужена до ключей SSH (`id_rsa*`, `id_ed25519*`…), иначе пропадали файлы вроде `id_utils.py`.
   Новый метод `DocumentSourcePort.locate` отличает папку от файла, отсутствующий путь —
   `KnowledgeSourceNotFoundException` (`300014`). Ключ документа в индексе — абсолютный путь
   файла или id сессии. Индексацию ведёт `KnowledgeIndexer`: одна на коллекцию, синхронная (фон
   и виртуальный поток — у RPC в шаге 10), отмена флагом между документами
   (`CancelIndexingUseCase`), пауза, пока `TurnCancellation.isTurnRunning()` (ход отмечают
   `ToolLoop` и `AgentEngineTurn`), смена модели эмбеддингов — полная переиндексация с новым
   профилем. Прогресс — `TurnOutputPort.onKnowledgeProgress` (по умолчанию ничего не делает,
   роутер передаёт дальше; CLI и RPC — в шагах 9–10). Удаление источника сразу убирает его
   документы из индекса. Сессии попадают в глобальную коллекцию `conversations`; метаданные
   сессии (название, дата) во фрагменты пока не пишутся.
7. ✅ **Поиск и инструмент `knowledge_search`.** `SearchKnowledgeQuery` (видимые коллекции сессии,
   проверка модели, слияние top-k по коллекциям); `KnowledgeTools` с `knowledge_search(query,
   collection?, limit?)`; `TurnTools` — третья группа контекстных инструментов для `chat` и
   `agent`; автоподстановка раздела `# Knowledge` в `SystemPromptBuilder` для моделей без
   инструментов, лимит `harness.knowledge.max-chars`, вид `knowledge` в `context.usage`. Флаг
   сессии `knowledgeEnabled` в строке `settings` JSONL, `ToggleKnowledgeUseCase`, resume берёт
   последнее значение. Тесты: набор инструментов по флагам, раздел в промпте, live-тест
   «ответь по документу» на `qwen3.5:27b` (модель вызывает `knowledge_search` до ответа).
   *Итог:* `SearchKnowledgeQueryService` эмбеддит запрос один раз, ищет во включённых видимых
   коллекциях и сливает результаты по близости (`limit` 1–20, по умолчанию 5); коллекция с
   другим профилем эмбеддингов останавливает весь поиск с `EmbeddingModelMismatchException`.
   Модели с инструментом раздел `# Knowledge` перечисляет имена коллекций: иначе ей неоткуда
   узнать, что искать и что передать в `collection`. Модели без инструментов раздел даёт
   найденные фрагменты целиком, пока они помещаются в `max-chars`; ошибка поиска не роняет ход, а
   попадает в раздел. `context.usage` оценивает фрагменты по последнему вопросу сессии. Чат через
   Claude Code базу знаний не видит (инструментов в нём нет, а меняющийся промпт перезапускал бы
   процесс), в `agent` инструмент есть. Строка `settings` всегда хранит оба флага. Добавлено
   `harness.knowledge.enabled`; `ToggleKnowledgeUseCase` вызовут CLI и RPC (шаги 9–10). Вид
   `knowledge` сразу добавлен в `protocol.ts` и разбивку контекста desktop. Live-тест —
   `KnowledgeLiveIT`.
8. ✅ **Выгрузка и загрузка.** `ExportCollectionUseCase` (`bundle`/`jsonl`, `--no-vectors`, пути
   относительно корня, без надгробий) и `ImportCollectionUseCase` (проверка версии, размерности и
   числа строк; та же модель — векторы как есть, другая — переэмбеддинг; конфликт имени —
   суффикс); `KnowledgeBundlePort` / `ZipKnowledgeBundleAdapter` (`java.util.zip`, запись NPY
   v1.0 вручную). Генерация `README.md` архива из шаблона. `docs/knowledge-export.md` — рецепты
   загрузки в Qdrant, Chroma, pgvector, LangChain, LlamaIndex. Тесты: круговой экспорт и импорт,
   импорт с другой моделью, повреждённый архив; проверка формата скриптом на Python
   (`numpy.load`, `qdrant-client` в режиме `:memory:`) — в `docs/knowledge-export.md` и ручном
   сценарии, не в CI.
   *Итог:* `ExportCollectionService`, `ImportCollectionService`, `ZipKnowledgeBundleAdapter` (+
   `NpyMatrix`), новый метод `VectorIndexPort.chunks`. Вместо путей «относительно корня» у каждого
   источника короткое имя: общего корня у источников нет. Загруженные документы живут только в
   индексе, поэтому появился вид источника `IMPORTED`: иначе первая же переиндексация удалила бы
   их. Другая модель или архив без векторов — переэмбеддинг без вопроса, `reembedded` в результате
   (спросить заранее могут CLI и desktop). `jsonl` обратно не загружается. Версии harness в
   манифесте нет: приложение её не знает, совместимость держит версия формата. Выгрузка держит
   коллекцию в памяти (≈ 100 МБ на 20 тыс. фрагментов) — пометка `shortcut:`. README архива —
   шапка и `docs/knowledge-export.md`, который сборка кладёт в ресурсы; hints ресурса и DTO архива
   уже в `NativeHintsConfig`. Рецепты NumPy, Qdrant, Chroma, LangChain и LlamaIndex выполнены на
   архиве с `qwen3-embedding:0.6b`; pgvector не запускался (нет PostgreSQL) — проверить в шаге 12.
9. ✅ **CLI.** REPL: `/kb`, `/kb on|off`, `/kb add [--project] <имя> <путь>…`, `/kb index <имя>`
   (прогресс в строке статуса), `/kb search <запрос>`, `/kb export <имя> [файл] [--format jsonl]
   [--no-vectors]`, `/kb import <файл>`, `/kb remove <имя>`; флаг `--no-knowledge`; подкоманды
   `harness kb …` для скриптов; автодополнение имён коллекций. Строка `◆ База знаний: …` при
   вызове инструмента. Обработчик `KnowledgeErrorHandler` в `in/cli/handlers/`.
   *Итог:* `KnowledgeCommand` (`harness kb …`, опция `--cwd`) и `KnowledgeSlashCommands`: `/kb`
   запускает те же подкоманды picocli в папке сессии, своё у REPL — `on|off`, кавычки и `~` в
   путях. `add` с именем существующей коллекции той же области добавляет в неё источники.
   Ctrl+C останавливает `index` после текущего документа и `import` перед следующей пачкой, код
   выхода — 1. `remove` спрашивает подтверждение в интерактивном терминале (`-y` — не спрашивать).
   Загрузка с переэмбеддингом сообщает о нём в итоге, заранее не спрашивает. Прогресс
   перерисовывается в одной строке, при перенаправленном выводе его нет. Строка
   `◆ База знаний: фрагментов — N (коллекции)` заменяет начало вывода `knowledge_search`, с
   `--verbose` он печатается целиком. `SlashArgumentCompleter` дополняет любой аргумент по словам
   перед ним. Проверено на живом Ollama в JVM; native и README — в шаге 12.
10. ✅ **RPC.** Методы `knowledge.*` и уведомления `knowledge.progress`, `knowledge.changed` из
    ADR-012, п. 8; `SessionState.knowledgeEnabled`; протокол `3`. DTO в `in/rpc/dto/`, мапперы
    MapStruct, `KnowledgeErrorHandler` в `in/rpc/handlers/`. `protocol.ts` обновлён; IT
    `ServeStdioIT`: создать коллекцию, проиндексировать, найти, выгрузить, загрузить.
    *Итог:* 11 методов `knowledge.*` в `in/rpc/method`, `RpcKnowledgeMapper`, обработчик
    `RpcKnowledgeErrorHandler` (префикс — как у остальных: имя без него занято бином CLI).
    Коллекция задаётся `id` или именем; `id` находит её из любой папки
    (`KnowledgeCatalog.resolve`), иначе настройки desktop не достали бы коллекцию, имя которой
    перекрыто, или коллекцию удалённого проекта. `knowledge.index`, `knowledge.import` и
    `knowledge.addSession` отвечают, когда закончат: каждый запрос и так идёт в своём виртуальном
    потоке, остальные методы не ждут. При `shutdown` и закрытии stdin `RpcKnowledge` прерывает
    эту работу, иначе процесс жил бы до конца индексации. `knowledge.cancel` останавливает только
    индексацию, отмены загрузки с переэмбеддингом нет. `session.start {knowledge}` — как
    `memory`. `knowledge.changed {collection, action: saved|deleted|indexed}`. DTO сразу в
    `NativeHintsConfig`. Сценарий IT — в `ServeTurnIT`: там уже есть диалог с процессом и
    заглушка Ollama. Протокол `3`: старые desktop и harness вместе не работают. Размера на диске
    в `KnowledgeCollection` пока нет — добавить в шаге 11; `api.ts` и preload — там же.
11. ✅ **Desktop.** Настройки → вкладка «База знаний»: коллекции по областям, источники (выбор
    папки или файла в системном диалоге), прогресс и отмена индексации, размер на диске,
    «Переиндексировать», «Выгрузить…» (формат, с векторами или без, предупреждение о тексте
    документов), «Загрузить…», удаление через `ConfirmDialog`. Switch «База знаний» в шапке и на
    вкладке «Контекст»; пункт «Добавить в базу знаний» в меню сессии; карточки источников в
    ответе (путь, строки, открыть файл). Unit-тесты store и e2e-сценарий «добавить папку →
    спросить → увидеть источник».
    *Итог:* store `knowledge.ts`, вкладка `KnowledgeSettings`, `KnowledgeSources` под карточкой
    `knowledge_search`. Источники читаются из текста результата инструмента (формат
    `KnowledgeTools`), поэтому видны и в восстановленных сессиях. Карточка файла открывает его в
    правой панели, карточка разговора — саму сессию; к строкам панель не прокручивает. Файл вне
    проекта main открывает, только если он лежит в источнике из `knowledge.list`. Документы
    загруженного архива не открываются: файлов нет. Коллекция создаётся пустой, добавление папки
    или файла сразу запускает индексацию. Размер на диске — `VectorIndexPort.sizeBytes` и
    `sizeBytes` в `KnowledgeCollection`. `MemorySwitch.tsx` стал `SessionSwitch.tsx` с двумя
    switch. `prefs.knowledgeEnabled` по умолчанию включён. Команда `/kb` (список,
    `on|off`, `search`, `index`) добавлена в desktop после приёмки; остальные её подкоманды
    открывают настройки.
12. ✅ **Native image и приёмка.** `NativeHintsConfig`: `KnowledgeTools`, DTO манифеста и строк;
    смоук-тест индексации, поиска, выгрузки и загрузки в native. Документация: `usage.md`,
    `run.md`, `desktop.md`, README, PDF-руководства (`docs/manuals`), строка этапа в
    `implementation-plan.md`. Definition of Done: `clean check`, live, native smoke, ручной
    сценарий: проиндексировать `docs/` этого репозитория, задать вопрос в чате и в проекте,
    сохранить разговор в базу знаний и найти его из нового чата, выгрузить коллекцию и загрузить
    её в Qdrant скриптом из `docs/knowledge-export.md`.
    *Итог:* в hints не было DTO файлов индекса (`KnowledgeManifest`, `JsonlChunkLine`,
    `JsonlFileLine`): без них база знаний в бинарнике не работала, а `serve` не отвечал на запрос.
    Два сценария в `NativeImageSmokeIT`: `harness kb` с ходом через `knowledge_search` и методы
    `knowledge.*`; тест `serve` обрывается через 60 с, если ответа нет. Ручной сценарий на
    бинарнике и живом Ollama: `docs/` — 42 файла, 622 фрагмента за 26 с; поиск из чата и из
    `agent`; разговор, сохранённый через `knowledge.addSession`, найден из нового чата; архив
    загружен в Qdrant и, впервые, в pgvector. Две детали из `docs/` (значение recall@5, код выхода
    `kb index` после Ctrl+C) поиск не нашёл, и модель так и ответила: recall@5 модели эмбеддингов
    — 0,57 (ADR-012). В руководствах — раздел о базе знаний в обоих PDF, демо-модель
    считает эмбеддинги по общим словам. В `implementation-plan.md` — этап M10.
13. ✅ **По желанию: семантическая выборка памяти.** Записи `memory.jsonl` эмбеддятся при
    сохранении; когда память не помещается в `harness.memory.max-chars`, в промпт попадают
    записи, близкие к вопросу, а затем самые новые (ADR-008, п. 4, дополняется). Тесты выборки
    на фейках.
    *Итог:* `MemoryVectors` поверх готовых `EmbeddingPort` и `VectorIndexPort`: векторы лежат в
    `knowledge/00000000-…` без текста и манифеста, нового порта и формата нет. Близкие к вопросу
    записи получают до половины лимита, остальное — самые новые: иначе постоянные предпочтения
    вытеснялись бы. Пока память помещается в лимит, вопрос не эмбеддится. Любой сбой эмбеддингов
    тихо возвращает прежнее поведение; пропущенные записи и записи другой модели досчитываются
    при следующем сохранении или выборке. Claude Code получает самые новые (смена промпта
    перезапускает его процесс), `context.usage` оценивает размер тоже по самым новым. На бинарнике
    и живом Ollama: 120 старых записей эмбеддятся при первом `/remember` за ≈ 4 с, факт из начала
    списка найден по вопросу, без модели эмбеддингов — нет.
