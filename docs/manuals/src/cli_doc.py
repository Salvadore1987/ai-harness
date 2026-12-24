import sys
sys.dont_write_bytecode = True
from common import *

body = f'''
<section class="cover">
  <div class="mark">⊢•⊣ Harness</div>
  <h1>Harness CLI</h1>
  <div class="sub">Правила INIT.md и команда /init, долговременная память, база знаний, skills, MCP-серверы, workflow и агенты: как это устроено, как настроить и как пользоваться.</div>
  <div class="meta">harness 0.1.0 · Java 25, Spring AI, GraalVM native image · декабрь 2026</div>
</section>

<h2 class="first" style="break-before:page">Содержание</h2>
<ol class="toc">
<li>Обзор CLI и режимы агента</li><li>Что модель видит в каждом ходе</li><li>Правила INIT.md и /init</li>
<li>Долговременная память</li><li>Skills</li><li>MCP-серверы</li><li>База знаний</li><li>Workflow: несколько агентов</li><li>Агенты</li><li>Конфигурация</li><li>Шпаргалка команд</li>
</ol>
<div class="note">Все терминальные фрагменты в документе — реальный вывод бинарника <code>harness</code>. Проект-пример — небольшой калькулятор на Java <code>~/projects/calc</code>, модель — <code>qwen3.5:27b</code> в Ollama; в разделе о Claude Code отвечает демо-<code>claude</code>.</div>

<h2>1. Обзор CLI и режимы агента</h2>
<p>Harness — AI-агент для терминала. Он работает с локальными моделями Ollama, с моделями Claude и с другими API-провайдерами (OpenAI, Gemini, Grok, Kimi, DeepSeek, любой OpenAI-совместимый сервер), собирается в native image и стартует за десятые доли секунды. В папке проекта модель работает как агент: читает и правит файлы, запускает команды и вызывает инструменты MCP-серверов, а перед изменениями спрашивает разрешение.</p>
<pre class="code">harness                                   # интерактивный режим (REPL)
harness --mode plan                       # сначала план, потом изменения
harness -p "Объясни, что такое CAP"       # один запрос, ответ в stdout
harness --mode auto -p "Исправь Calc.add и запусти тесты"
harness --resume                          # продолжить последнюю сессию папки
harness --no-memory                       # запуск без долговременной памяти</pre>
<h3>Режимы агента</h3>
<table>
<tr><th>Режим</th><th>Что агент делает без вопроса</th></tr>
<tr><td><code>plan</code></td><td>Только читает, затем показывает план на утверждение</td></tr>
<tr><td><code>manual</code></td><td>Только читает; о правках, командах и загрузке страниц спрашивает. Режим по умолчанию</td></tr>
<tr><td><code>accept-edits</code></td><td>Читает и правит файлы проекта</td></tr>
<tr><td><code>auto</code></td><td>Всё, кроме опасных команд (<code>rm -…</code>, <code>sudo</code>, <code>git push</code> …) и правок вне проекта</td></tr>
</table>
<p>Режим задают <code>--mode</code> и <code>/mode</code>. Вопрос показывает команду целиком или diff правки. <code>1</code> разрешает вызов, <code>2</code> разрешает такую команду в проекте навсегда, <code>3</code> отклоняет; текст после <code>3</code> получает модель:</p>
{term("approve")}
<p>В режиме <code>plan</code> модель изучает проект и ничего не меняет, пока вы не утвердите план. Ответ <code>2</code> переводит сессию в <code>accept-edits</code>:</p>
{term("plan")}
<p>«Разрешать всегда» пишет правило в <code>.harness/settings.json</code> проекта. Правила можно добавить и вручную: <code>allow</code> снимает вопрос, <code>ask</code> дополняет список опасных команд, <code>*</code> означает любой текст:</p>
<pre class="code">{{ "permissions": {{
    "allow": ["run_command(./gradlew test*)", "http_fetch"],
    "ask":   ["run_command(docker *)"] }} }}</pre>
<div class="warn"><b>Это не песочница.</b> Скрипт может обойти список опасных команд, а чужой репозиторий — принести свой <code>allow</code>: просмотрите его <code>.harness/settings.json</code>. В скриптах спросить некого, поэтому вызовы с вопросом отклоняются; для <code>-p</code> с правками нужен <code>--mode auto</code> или правило <code>allow</code>.</div>
<h3>Что ещё настраивается</h3>
<p>Пять механизмов из этого документа настраивают поведение и знания модели без изменения кода:</p>
<table>
<tr><th>Механизм</th><th>Что это</th><th>Где хранится</th><th>Кто пишет</th></tr>
<tr><td><b>INIT.md</b></td><td>Правила: как устроен проект, как собирать, что нельзя</td><td><code>~/.harness/INIT.md</code>, <code>&lt;проект&gt;/INIT.md</code></td><td>Вы или модель через <code>/init</code></td></tr>
<tr><td><b>Память</b></td><td>Короткие факты и предпочтения</td><td><code>~/.harness/memory.jsonl</code></td><td>Вы (<code>/remember</code>) или модель (<code>memory_save</code>)</td></tr>
<tr><td><b>Skills</b></td><td>Инструкции под задачу, загружаются по требованию</td><td><code>~/.harness/skills</code>, <code>&lt;проект&gt;/.harness/skills</code></td><td>Вы; формат Claude Code</td></tr>
<tr><td><b>MCP</b></td><td>Инструменты внешних серверов</td><td><code>~/.harness/mcp.json</code>, <code>config.yml</code></td><td>Вы</td></tr>
<tr><td><b>База знаний</b></td><td>Поиск по смыслу в ваших документах</td><td><code>~/.harness/knowledge</code></td><td>Вы (<code>harness kb</code>)</td></tr>
</table>
<p>Полный список опций — <code>harness --help</code>:</p>
{term("help", cmd="harness --help")}

<h2>2. Что модель видит в каждом ходе</h2>
<p>Harness собирает системное сообщение заново на каждый ход. Поэтому правка <code>INIT.md</code>, новый факт памяти или новый skill действуют со следующего хода, без перезапуска. В историю сессии эти части не попадают.</p>
<div class="stack">
  <div><b>1. Системный промпт harness</b><span>режим, правила работы с инструментами</span></div>
  <div><b>2. Общие правила</b><span>~/.harness/INIT.md</span></div>
  <div><b>3. Правила проекта</b><span>&lt;проект&gt;/INIT.md · вместе с общими ≤ HARNESS_INSTRUCTIONS_MAX_CHARS</span></div>
  <div><b>4. Память</b><span>общие + проектные факты · ≤ HARNESS_MEMORY_MAX_CHARS · только если память включена</span></div>
  <div><b>5. Список skills</b><span>«имя — описание» · ≤ HARNESS_SKILLS_MAX_CHARS</span></div>
  <div><b>6. История сессии</b><span>сжимается при 80 % окна</span></div>
</div>
<p>Правила <code>INIT.md</code> важнее памяти. Инструменты (встроенные, <code>memory_*</code>, <code>skill</code>, <code>mcp__*</code>) передаются модели отдельно. Сколько занимает каждая часть, показывает <code>/context</code>:</p>
'''
# context snippet: last lines of memory scene
import re as _re
mem = term("memory", drop_banner=True)
ctx_lines = mem.split('\n')
idx = [i for i,l in enumerate(ctx_lines) if '/context' in l]
ctx = '\n'.join(ctx_lines[idx[-1]:]) if idx else ''
body += f'<figure class="term"><div class="bar"><i></i><i></i><i></i><span>zsh — harness</span></div><pre>{ctx}</pre></figure>'

body += f'''
<h2>3. Правила INIT.md и /init</h2>
<p>Правила пишутся в Markdown, как <code>CLAUDE.md</code> в Claude Code:</p>
<table>
<tr><th>Файл</th><th>Где действует</th></tr>
<tr><td><code>~/.harness/INIT.md</code></td><td>Во всех сессиях и чатах</td></tr>
<tr><td><code>&lt;проект&gt;/INIT.md</code></td><td>В сессиях этого проекта (рабочая папка <code>--cwd</code>)</td></tr>
</table>
<ul>
<li>Сначала идут общие правила, затем правила проекта. Действуют в проектах и в чатах.</li>
<li>Родительские папки не просматриваются — нужен файл именно в рабочей папке.</li>
<li>Вместе файлы ограничены <code>HARNESS_INSTRUCTIONS_MAX_CHARS</code> (по умолчанию 8000) символов. Сверх лимита текст обрезается, и модель видит пометку об этом.</li>
</ul>
<h3>Команда /init</h3>
<p><code>/init</code> в папке проекта создаёт <code>INIT.md</code> за вас. Модель изучает проект в агентном ходе — смотрит структуру, файлы сборки, исходники — и записывает разделы «Проект», «Сборка и запуск», «Структура», «Соглашения» и «Нельзя». Ход идёт в режиме сессии, поэтому <code>manual</code> спрашивает перед записью файла.</p>
{term("init")}
<p>Если файл уже есть, модель дополняет его и не удаляет ваши правила. Получившийся файл — обычный Markdown, его стоит просмотреть и поправить:</p>
<pre class="code">{html.escape(open(D + "/cli-fx/calc/INIT.md").read())}</pre>
<table>
<tr><th>Команда</th><th>Что делает</th></tr>
<tr><td><code>/init</code></td><td>Модель изучает проект и пишет или дополняет <code>INIT.md</code></td></tr>
<tr><td><code>/init status</code></td><td>Какие файлы правил действуют, их размер, пометка об обрезке</td></tr>
<tr><td><code>/init --global</code></td><td>Путь общего <code>~/.harness/INIT.md</code> (правится вручную)</td></tr>
</table>
<div class="note"><b>Модель без tool calling</b> ничего не изучает: <code>/init</code> создаёт шаблон с пустыми разделами, а существующий файл не трогает. <b>В чате</b> (без проекта) <code>/init</code> недоступен.</div>

<h2>4. Долговременная память</h2>
<p>Память — короткие факты, которые сохраняются между сессиями:</p>
<ul>
<li><b>общие</b> видны во всех чатах и сессиях — например, язык или стиль ответов;</li>
<li><b>проектные</b> видны только сессиям своего проекта — например, как запускать тесты.</li>
</ul>
<p>Записи хранятся в <code>~/.harness/memory.jsonl</code>; в папку проекта harness ничего не пишет. Запись — до 1000 символов.</p>
<h3>Факты от пользователя и от модели</h3>
<p>Вы добавляете факты командой <code>/remember</code>. Модель пишет память сама — инструментами <code>memory_save</code> и <code>memory_forget</code>, когда вы просите что-то запомнить или называете устойчивое предпочтение. Каждое изменение видно в выводе строкой <code>◆ Запомнено</code> или <code>◆ Забыто</code>, и его можно отменить через <code>/forget</code>.</p>
{term("memory")}
<table>
<tr><th>Команда</th><th>Что делает</th></tr>
<tr><td><code>/remember &lt;текст&gt;</code></td><td>Запомнить общий факт</td></tr>
<tr><td><code>/remember --project &lt;текст&gt;</code></td><td>Запомнить факт для текущего проекта (в чате недоступно)</td></tr>
<tr><td><code>/memory</code></td><td>Включена ли память и какие записи видит сессия, с короткими id</td></tr>
<tr><td><code>/forget &lt;id&gt;</code></td><td>Удалить запись по id из <code>/memory</code></td></tr>
<tr><td><code>/memory on|off</code></td><td>Включить или выключить память в этой сессии</td></tr>
<tr><td><code>/memory export [файл]</code></td><td>Вся память в Markdown</td></tr>
</table>
<h3>Включение и выключение</h3>
<p>Память включена по умолчанию (<code>HARNESS_MEMORY_ENABLED</code>). <code>--no-memory</code> выключает её на запуск, <code>/memory off</code> — в текущей сессии. Записи при этом сохраняются, просто не попадают в промпт, а инструменты памяти модели не предлагаются. Флаг хранится в файле сессии, и <code>--resume</code> его восстанавливает.</p>
{term("memory-off", drop_banner=True)}
<p>Обратите внимание: в выключенной сессии <code>/context</code> не показывает раздел «память».</p>
<h3>Правила и ограничения</h3>
<ul>
<li>Память идёт в промпт после правил <code>INIT.md</code>; правила важнее.</li>
<li>Раздел ограничен <code>HARNESS_MEMORY_MAX_CHARS</code> (4000) символами: если записи не помещаются, до половины места получают близкие по смыслу к вопросу (нужна модель эмбеддингов, см. раздел 7), остальное — самые свежие, а модель видит, сколько пропущено.</li>
<li>Секреты модель сохранять не должна — об этом сказано в её промпте. Не просите её запомнить пароли и ключи.</li>
<li>В чатах инструменты памяти тоже работают, если модель умеет tool calling: ход идёт только с ними, к файлам и командам доступа нет.</li>
</ul>

<h2>5. Skills</h2>
<p>Skill — папка с файлом <code>SKILL.md</code>: YAML-frontmatter с <code>name</code> и <code>description</code>, дальше инструкции. Рядом можно положить шаблоны, примеры и скрипты. Формат тот же, что у Claude Code, — готовые skills копируются без правок.</p>
<pre class="code">{html.escape(open(D + "/cli-fx/calc/.harness/skills/commit-message/SKILL.md").read())}</pre>
<table>
<tr><th>Папка</th><th>Кто видит</th></tr>
<tr><td><code>~/.harness/skills/&lt;имя&gt;/SKILL.md</code></td><td>Все сессии и чаты</td></tr>
<tr><td><code>&lt;проект&gt;/.harness/skills/&lt;имя&gt;/SKILL.md</code></td><td>Сессии проекта; перекрывает общий skill с тем же именем</td></tr>
</table>
<ul>
<li><code>name</code> — латиница в нижнем регистре, цифры и <code>-</code>, до 64 символов; <code>description</code> обязательно, до 1024 символов.</li>
<li>Остальные поля frontmatter (<code>allowed-tools</code> и др.) игнорируются. Skill с ошибкой пропускается, причина пишется в <code>~/.harness/logs/harness.log</code>.</li>
<li>Новый или изменённый skill действует со следующего хода, без перезапуска.</li>
</ul>
<h3>Как модель использует skills</h3>
<p>Модель видит только список «имя — описание». Когда запрос подходит под описание, она загружает инструкции инструментом <code>skill</code> и следует им. Файлы из папки skill она читает <code>read_file</code> в сессии проекта.</p>
{term("skills")}
<h3>Вызов skill вручную</h3>
<p><code>/&lt;имя&gt; [аргументы]</code> вызывает skill самому: его инструкции идут в ход вслед за вашим текстом. Встроенные команды важнее одноимённых skills — для них есть <code>/skill &lt;имя&gt; [аргументы]</code>.</p>
{term("skill-invoke", drop_banner=True)}
<div class="warn">Skill — только текст, сам он ничего не выполняет. Скрипты из его папки агент запускает через <code>run_command</code>, как любые команды. Skills и <code>INIT.md</code> из чужого репозитория — инструкции его автора для модели: просмотрите их, прежде чем запускать агента.</div>
<p>В чате skills работают, если модель умеет tool calling: ход идёт с инструментами <code>skill</code> и памяти, к файлам доступа нет. В чате видны только общие skills.</p>

<h2>6. MCP-серверы</h2>
<p>Model Context Protocol подключает к агенту инструменты внешних серверов: файловые системы, базы данных, трекеры задач, внутренние API. Инструменты доступны модели под именами <code>mcp__&lt;сервер&gt;__&lt;инструмент&gt;</code>, поэтому никогда не конфликтуют со встроенными.</p>
<h3>stdio-серверы: ~/.harness/mcp.json</h3>
<p>Формат тот же, что у Claude Desktop:</p>
<pre class="code">{{
  "mcpServers": {{
    "filesystem": {{
      "command": "npx",
      "args": ["-y", "@modelcontextprotocol/server-filesystem", "/Users/me/proj"]
    }},
    "clock": {{ "command": "node", "args": ["/opt/mcp/clock.mjs"] }}
  }}
}}</pre>
<h3>Streamable HTTP-серверы: ~/.harness/config.yml</h3>
<p>Адрес задаётся в настройках Spring AI, заголовки — в <code>harness.mcp.headers</code>. Значения заголовков лучше брать из переменных окружения; пустой заголовок не отправляется.</p>
<pre class="code">spring:
  ai:
    mcp:
      client:
        streamable-http:
          connections:
            remote: {{ url: https://mcp.example.com, endpoint: /mcp }}
harness:
  mcp:
    headers:
      remote:
        Authorization: "Bearer ${{REMOTE_MCP_TOKEN:}}"</pre>
<h3>Подключение и использование</h3>
<ul>
<li>Серверы подключаются в фоне после запуска, REPL их не ждёт. Первый агентный ход или <code>/tools</code> дожидается подключения.</li>
<li>Недоступный сервер пропускается с предупреждением <code>⚠ MCP-сервер «…» недоступен: …</code>, остальные инструменты продолжают работать.</li>
<li>Список инструментов фиксируется на всю сессию.</li>
<li><code>/tools [префикс]</code> показывает инструменты; имя сервера — во второй колонке (<code>builtin</code> у встроенных).</li>
<li>Таймаут запроса — <code>HARNESS_MCP_REQUEST_TIMEOUT</code> (30 с).</li>
</ul>
{term("mcp")}
<p>Вызов MCP-инструмента выглядит в выводе так же, как встроенный: строка <code>⏺ имя(аргументы)</code> и первые строки результата.</p>
<div class="note">MCP-инструменты доступны в сессиях проекта. В <code>manual</code> и <code>accept-edits</code> о каждом вызове harness спрашивает, в <code>plan</code> они отклоняются. В Harness Desktop серверы и их состояние видны в правой панели, раздел «Инструменты».</div>

<h2>7. База знаний</h2>
<p>База знаний — коллекции ваших папок и файлов, в которых модель ищет по смыслу и отвечает со ссылкой на источник. Всё локально: векторы считает Ollama, индекс лежит в <code>~/.harness/knowledge</code>. Один раз скачайте модель эмбеддингов: <code>ollama pull qwen3-embedding:0.6b</code>.</p>
<h3>Собрать коллекцию</h3>
{term("kb-add", cmd="harness kb add handbook ~/Documents/handbook")}
{term("kb-index", cmd="harness kb index handbook")}
<p>Коллекция видна всем сессиям, с <code>--project</code> — только сессиям этого проекта. После правок файлов запустите <code>kb index</code> ещё раз: обрабатываются только новые и изменённые. Индексируются текст и код до 1 МБ; пропускаются <code>.gitignore</code> и <code>.harnessignore</code>, папки сборки и похожее на секреты (<code>.env*</code>, ключи, <code>*credentials*</code>). PDF и DOCX не поддерживаются.</p>
<h3>Спросить</h3>
<p>Модель сама вызывает <code>knowledge_search</code> в проектах и в чатах. Модели без tool calling harness подставляет найденные фрагменты в промпт. <code>/kb search</code> показывает, что находит поиск, без модели:</p>
{term("kb")}
<h3>Выгрузить и загрузить</h3>
{term("kb-export", cmd="harness kb export handbook .")}
<p>Архив загружается на другой машине командой <code>harness kb import</code>, а в Qdrant, Chroma, pgvector, LangChain и LlamaIndex — по примерам из <code>README.md</code> внутри архива. <code>--format jsonl</code> пишет один файл для других систем, <code>--no-vectors</code> — только текст.</p>
<div class="warn">Выгрузка содержит текст ваших документов: передавайте её так же осторожно, как сами документы.</div>
<div class="note">Векторы разных моделей несравнимы: после смены <code>HARNESS_KNOWLEDGE_EMBEDDING_MODEL</code> выполните <code>kb index</code> для каждой коллекции.</div>

<h2>8. Workflow: несколько агентов</h2>
<p>Workflow — граф из агентов на разных моделях и решений человека. Порядок работы задаёт граф, а не модель: каждый узел завершается одним из своих исходов, исход ведёт по своей стрелке. Несколько стрелок от одного исхода запускают ветки одновременно, узел <code>join</code> ждёт их все. Файл <code>&lt;имя&gt;.yml</code> лежит в <code>.harness/workflows</code> проекта или в <code>~/.harness/workflows</code>; проектный скрывает общий с тем же именем. В проекте-примере — workflow <code>feature</code>: план, утверждение человеком, код и две проверки параллельно.</p>
<pre class="code">name: feature
start: plan
nodes:
  plan:
    type: agent
    provider: ollama
    model: qwen3.5:27b
    tools: [read_file, glob, grep]
    prompt: |
      Составь план, файлы не меняй. Задача: {{{{input}}}}
      Замечания к прошлому плану: {{{{approve}}}}
    outcomes:
      done: [approve]
  approve:
    type: decision
    prompt: "Утвердить план?\n\n{{{{plan}}}}"
    outcomes:
      approved: [code]
      rework: [plan]
  code:                     # tools: read_file, write_file, edit_file
    ...
    outcomes:
      done: [bugs, style]   # две ветки одновременно
  bugs: ...                 # обе ведут в reviews
  style: ...
  reviews:
    type: join
    outcomes:
      done: [end]</pre>
<p>В промпте <code>{{{{input}}}}</code> — задача запуска, <code>{{{{узел}}}}</code> — ответ узла или комментарий к решению. Все поля и правила графа — в спецификации <code>docs/multi-agent-workflows/spec.md</code>. <code>list</code> показывает workflow папки и число проблем, <code>validate</code> — сами проблемы:</p>
{term("workflow-list", cmd="harness workflow list")}
{term("workflow-validate", cmd="harness workflow validate feature")}
<p><code>run</code> показывает, каким провайдерам уйдут данные проекта и какие узлы меняют файлы, и спрашивает подтверждение (<code>-y</code> — без вопроса). Затем проверяет провайдеры, модели и инструменты — до первого платного вызова. Вывод идёт строками с префиксом узла, строки параллельных веток не рвутся. Узел решения спрашивает исход и комментарий для следующих узлов:</p>
{term("workflow-run", cmd="harness workflow run feature -y -p 'Проверка делителя в Calc'")}
<p>Пустой ответ на вопрос оставляет запуск ждать, <code>Ctrl+C</code> отменяет его. <code>runs</code> показывает запуски папки, <code>resume &lt;id&gt;</code> продолжает упавший, отменённый или ждущий запуск; готовые узлы не повторяются. Без терминала вопросов нет: в stdout — только ответ последнего узла, код выхода 3 значит «ждёт решения», а в stderr напечатана команда <code>resume --outcome</code>.</p>
{term("workflow-runs", cmd="harness workflow runs")}
<div class="warn">Узлы вызывают свои инструменты без вопросов; опасные команды и запись вне проекта отклоняются. Проектный workflow приходит с репозиторием — прочитайте его промпты и сводку перед запуском. Снимки и ленты запусков в <code>~/.harness/workflow-runs</code> содержат код проекта.</div>

<h2>9. Агенты</h2>
<p>Агент — именованная роль со своими моделью, скиллами, правами и памятью. Файл <code>&lt;имя&gt;.md</code> лежит в <code>.harness/agents</code> проекта или в <code>~/.harness/agents</code>; проектный скрывает общего с тем же именем. Формат — субагенты Claude Code с полями harness <code>provider</code> и <code>thinking</code>, тело файла — системный промпт:</p>
<pre class="code">{html.escape(open(D + "/cli-fx/calc/.harness/agents/java-reviewer.md").read())}</pre>
<p>Файл можно написать руками или командами <code>harness agents add</code> и <code>edit</code>. <code>permissionMode: plan</code> разрешает агенту только читать, <code>memory: user</code> или <code>project</code> даёт ему собственную память. <code>validate</code> проверяет модель, провайдера и скиллы:</p>
{term("agents-list", cmd="harness agents list")}
{term("agents-validate", cmd="harness agents validate")}
<h3>Агенты в чате</h3>
<p>Назовите агента в сообщении: модель передаст ему задачу и получит ответ. Переписку агент не видит. Несколько агентов работают одновременно (<code>HARNESS_AGENT_MAX_PARALLEL</code>, по умолчанию 4), их строки начинаются с имени; файлы меняет один агент за раз. Агент может вызвать других агентов, до трёх уровней.</p>
{term("agents-run")}
<div class="note">Называйте агента по имени. Выбрать его по описанию модель тоже может, но локальная модель с thinking часто берётся за задачу сама. О таком запуске harness спросит в любом режиме; вопрос убирает <code>/agents auto on</code>. Если памяти не хватает на параллельные запросы, поставьте <code>HARNESS_AGENT_MAX_PARALLEL=1</code>.</div>
<p>Агента можно создать и просьбой. Файл появится только после согласия, которое спрашивается в любом режиме:</p>
{term("agents-create")}
<h3>Агент в узле workflow</h3>
<p>Вместо <code>provider</code>, <code>model</code>, <code>thinking</code> и <code>tools</code> узел называет агента: <code>agent: java-reviewer</code>. Вопросов в запуске нет: вызов, о котором агент спросил бы в чате, отклоняется.</p>
{term("agents-workflow", cmd="harness workflow run review -y -p 'Calc: ошибки и крайние случаи'")}
<h3>Обмен с Claude Code</h3>
<p><code>export</code> копирует файл агента, <code>import</code> создаёт агента из файла, в том числе из <code>.claude/agents</code>. Модель Ollama Claude Code не знает, поэтому для него нужен <code>--model-inherit</code>: настоящая модель останется в поле <code>harness-model</code>, и <code>import</code> её вернёт. <code>harness agents doc</code> описывает всех агентов одним документом.</p>
{term("agents-export", cmd="harness agents export java-reviewer --model-inherit")}

<h2>10. Конфигурация</h2>
<p>Значения задаются переменными окружения или в <code>~/.harness/config.yml</code>.</p>
<table>
<tr><th>Переменная</th><th>По умолчанию</th><th>Назначение</th></tr>
<tr><td><code>HARNESS_HOME</code></td><td><code>~/.harness</code></td><td>Сессии, память, skills, <code>INIT.md</code>, <code>config.yml</code>, <code>mcp.json</code>, логи</td></tr>
<tr><td><code>HARNESS_INSTRUCTIONS_MAX_CHARS</code></td><td>8000</td><td>Символов из <code>INIT.md</code> (общего и проекта вместе)</td></tr>
<tr><td><code>HARNESS_MEMORY_ENABLED</code></td><td><code>true</code></td><td>Подставлять память в новые сессии</td></tr>
<tr><td><code>HARNESS_MEMORY_MAX_CHARS</code></td><td>4000</td><td>Символов записей памяти в промпте</td></tr>
<tr><td><code>HARNESS_KNOWLEDGE_ENABLED</code></td><td><code>true</code></td><td>Искать в базе знаний в новых сессиях</td></tr>
<tr><td><code>HARNESS_KNOWLEDGE_EMBEDDING_MODEL</code></td><td><code>qwen3-embedding:0.6b</code></td><td>Модель эмбеддингов в Ollama</td></tr>
<tr><td><code>HARNESS_SKILLS_MAX_CHARS</code></td><td>4000</td><td>Символов списка skills в промпте</td></tr>
<tr><td><code>HARNESS_MCP_REQUEST_TIMEOUT</code></td><td><code>30s</code></td><td>Таймаут запроса к MCP-серверу</td></tr>
<tr><td><code>HARNESS_AGENT_MAX_ITERATIONS</code></td><td>25</td><td>Запросов к модели в одном агентном ходе</td></tr>
<tr><td><code>HARNESS_AGENT_MAX_PARALLEL</code></td><td>4</td><td>Агентов одновременно в одном ходе, от 1 до 16</td></tr>
<tr><td><code>HARNESS_AGENT_MAX_DEPTH</code></td><td>3</td><td>Уровней вложенности агентов, от 1 до 5</td></tr>
<tr><td><code>HARNESS_AGENT_AUTOSTART</code></td><td><code>false</code></td><td>Запускать без вопроса агентов, которых модель выбрала сама</td></tr>
<tr><td><code>HARNESS_TOOLS_MAX_OUTPUT_CHARS</code></td><td>8000</td><td>Предел вывода инструмента для модели</td></tr>
<tr><td><code>HARNESS_MASTER_KEY_STORE</code></td><td><code>auto</code></td><td>Где мастер-ключ хранилища API-ключей: Keychain или <code>~/.harness/vault.key</code> (<code>file</code>)</td></tr>
</table>
<p>Логи пишутся только в <code>~/.harness/logs/harness.log</code>: консоль занята диалогом. Туда же попадают причины, по которым пропущен skill или не подключился MCP-сервер.</p>

<h3>Провайдеры</h3>
<p>Кроме <code>ollama</code> и <code>anthropic</code> из окружения, провайдеры добавляются по шаблонам командой <code>harness providers add</code>: шаблон задаёт адрес и модель по умолчанию, ключ вводится без эха или через <code>--api-key-stdin</code> и хранится зашифрованным в <code>~/.harness/vault.json</code>. Любой OpenAI-совместимый сервер — vLLM, LM Studio, Ollama через <code>/v1</code> — подключается шаблоном <code>openai-compatible</code>:</p>
{term("providers-add", cmd="harness providers add lmstudio --preset openai-compatible --name 'LM Studio' --base-url http://localhost:1234/v1 --model qwen3.5:27b --no-key")}
<p><code>harness providers test</code> запрашивает список моделей и короткий ответ модели по умолчанию, <code>list</code> показывает всех провайдеров с концом ключа и источником:</p>
{term("providers-test", cmd="harness providers test lmstudio")}
{term("providers-list", cmd="harness providers list")}
<p>Дальше провайдер выбирается как обычно: <code>harness --provider lmstudio</code> или <code>/provider lmstudio</code> в REPL. <code>harness providers edit</code> меняет переданные значения, <code>remove</code> удаляет провайдера вместе с ключом; в REPL тот же список показывает <code>/providers</code>.</p>
<h3>Claude Code как движок агента</h3>
<p>Шаблон <code>claude-code</code> отдаёт агентный ход установленному Claude Code CLI: модель и цикл вызовов ведёт <code>claude</code>, а инструменты, <code>INIT.md</code>, память и skills остаются от harness. Встроенные инструменты Claude Code выключены; harness поднимает для процесса <code>claude</code> MCP-сервер на <code>127.0.0.1</code> со своими инструментами. <code>claude</code> ищется в <code>PATH</code>, затем в login shell; другой путь задаёт <code>--option executable=…</code>.</p>
{term("claude-code-add", cmd="harness providers add claude-code --preset claude-code --model sonnet")}
<p>Вход по подписке (<code>claude /login</code>) — <b>только для личного использования</b> со своим неизменённым <code>claude</code>. Если harness пользуются другие люди, нужен вход по ключу: <code>--option auth=api-key --set-key</code>. Другие опции — <code>effort</code> (<code>low</code> … <code>max</code>) и <code>maxTurns</code>. Агентный ход выглядит так же, как с другими провайдерами, — инструмент вызывает Claude Code, выполняет harness:</p>
{term("claude-code-turn", cmd="harness --provider claude-code -p 'Посмотри Calc.java: что может сломаться?'")}
<p>Сессия держит один процесс <code>claude</code> и после перезапуска продолжается через <code>--resume</code>. <code>/compact</code> сжимает историю внутри Claude Code, <code>/context</code> показывает токены, окно и стоимость из последнего хода.</p>

<h2>11. Шпаргалка команд</h2>
<table>
<tr><th>Команда</th><th>Действие</th></tr>
<tr><td colspan="2"><b>Правила</b></td></tr>
<tr><td><code>/init</code></td><td>Модель изучает проект и пишет <code>INIT.md</code></td></tr>
<tr><td><code>/init status</code></td><td>Какие правила действуют</td></tr>
<tr><td><code>/init --global</code></td><td>Путь общего <code>INIT.md</code></td></tr>
<tr><td colspan="2"><b>Память</b></td></tr>
<tr><td><code>/remember [--project] &lt;текст&gt;</code></td><td>Запомнить факт: общий или проекта</td></tr>
<tr><td><code>/memory</code></td><td>Записи, которые видит сессия</td></tr>
<tr><td><code>/memory on|off</code></td><td>Память в этой сессии</td></tr>
<tr><td><code>/memory export [файл]</code></td><td>Память в Markdown</td></tr>
<tr><td><code>/forget &lt;id&gt;</code></td><td>Удалить запись</td></tr>
<tr><td><code>--no-memory</code></td><td>Запуск без памяти</td></tr>
<tr><td colspan="2"><b>База знаний</b></td></tr>
<tr><td><code>/kb</code></td><td>Включена ли база знаний и какие коллекции видит сессия</td></tr>
<tr><td><code>/kb on|off</code>, <code>--no-knowledge</code></td><td>База знаний в этой сессии; запуск без неё</td></tr>
<tr><td><code>/kb add [--project] &lt;имя&gt; &lt;путь&gt;…</code></td><td>Создать коллекцию или добавить источники</td></tr>
<tr><td><code>/kb index &lt;имя&gt;</code></td><td>Проиндексировать изменения</td></tr>
<tr><td><code>/kb search &lt;запрос&gt;</code></td><td>Ближайшие фрагменты</td></tr>
<tr><td><code>/kb export &lt;имя&gt; [файл]</code>, <code>/kb import &lt;файл&gt;</code></td><td>Выгрузить коллекцию, загрузить архив</td></tr>
<tr><td><code>/kb remove &lt;имя&gt;</code></td><td>Удалить коллекцию; документы остаются</td></tr>
<tr><td colspan="2"><b>Skills</b></td></tr>
<tr><td><code>/skills</code></td><td>Общие skills и skills проекта</td></tr>
<tr><td><code>/&lt;skill&gt; [аргументы]</code></td><td>Вызвать skill</td></tr>
<tr><td><code>/skill &lt;имя&gt; [аргументы]</code></td><td>Вызвать skill, чьё имя занято командой</td></tr>
<tr><td colspan="2"><b>Workflow</b></td></tr>
<tr><td><code>harness workflow list</code>, <code>validate &lt;имя&gt;</code></td><td>Workflow папки; проблемы графа</td></tr>
<tr><td><code>harness workflow run &lt;имя&gt; -p &lt;задача&gt; [-y]</code></td><td>Запуск; <code>-y</code> — без подтверждения сводки</td></tr>
<tr><td><code>harness workflow runs</code></td><td>Запуски папки</td></tr>
<tr><td><code>harness workflow resume &lt;id&gt; [--outcome &lt;исход&gt;] [--comment &lt;текст&gt;]</code></td><td>Продолжить запуск или принять решение</td></tr>
<tr><td colspan="2"><b>Агенты</b></td></tr>
<tr><td><code>/agents</code>, <code>/agents auto on|off</code></td><td>Агенты сессии; запуск без вопроса тех, кого выбрала модель</td></tr>
<tr><td><code>harness agents list</code>, <code>validate [имя]</code></td><td>Агенты папки; их проблемы</td></tr>
<tr><td><code>harness agents add|edit|remove &lt;имя&gt;</code></td><td>Создать, изменить, удалить</td></tr>
<tr><td><code>harness agents export &lt;имя&gt;</code>, <code>import &lt;файл&gt;</code>, <code>doc</code></td><td>Выгрузить, загрузить, описать всех</td></tr>
<tr><td colspan="2"><b>Инструменты и контекст</b></td></tr>
<tr><td><code>/tools [префикс]</code></td><td>Инструменты агента, включая MCP (<code>/tools mcp</code>)</td></tr>
<tr><td><code>/context</code></td><td>Сколько токенов занимают промпт, правила, skills, память и история</td></tr>
<tr><td><code>/mode plan|manual|accept-edits|auto</code></td><td>Что агент делает без вопроса; без аргумента — текущий режим</td></tr>
<tr><td><code>/export [файл] [--memory] [--agents]</code></td><td>Сессия в Markdown, с <code>--memory</code> — и записи памяти, с <code>--agents</code> — работа агентов</td></tr>
</table>
'''
open(f'{D}/build/harness-cli.html', 'w').write(page('Harness CLI — INIT.md, память, база знаний, skills и MCP', body))
print('ok')
