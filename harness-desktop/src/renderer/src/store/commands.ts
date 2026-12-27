import { isHarnessFailure, type HarnessApi } from '@shared/api';
import type { Mode } from '@shared/protocol';
import { sourceSession } from '../lib/knowledge';
import { MODEL_NAME_LENGTH, resolveModel, shortModelName } from '../lib/models';
import { MODE_LABEL } from '../lib/modes';
import { SLASH_COMMANDS, skillCall, type SlashInput } from '../lib/slash';
import { toolLabel } from '../lib/tools';
import type { ChatNotice, ChatStore } from './chat';
import type { ExportStore } from './export';
import type { MemoryStore } from './memory';
import type { SkillsStore } from './skills';
import {
  contextCwd,
  contextSessions,
  isChatContext,
  isChatSession,
  type WorkspaceStore,
} from './workspace';

/** Subcommands of the REPL that need a file dialog or a confirmation: the settings have both. */
const KB_IN_SETTINGS = ['add', 'export', 'import', 'remove'];
const MODES: readonly Mode[] = ['chat', 'plan', 'manual', 'accept-edits', 'auto'];
const numbers = new Intl.NumberFormat('ru-RU');

export interface CommandRunner {
  /**
   * Runs a slash command, or calls the skill it names; output and errors go to the chat feed.
   * `files` go with the message of a skill, `/skill` or `/fork`.
   */
  run(input: SlashInput, files?: readonly string[]): Promise<void>;
  /**
   * «Инициализировать (INIT.md)» of a project: runs `/init` in the current session of that
   * project, or in a new one.
   */
  initProject(project: string): Promise<void>;
  /**
   * «Запомнить» of a session: opens it, turns its memory on and asks the model to save the
   * lasting facts of the conversation with `memory_save`.
   */
  rememberSession(sessionId: string, cwd: string): Promise<void>;
  /** «Добавить в базу знаний» of a session; the outcome is shown over the feed. */
  addSessionToKnowledge(sessionId: string): Promise<void>;
}

/** Request of «Запомнить»: the model saves the facts itself, one `memory_save` call each. */
export function rememberPrompt(project: boolean): string {
  return [
    'Запомни главное из этого разговора: вызови memory_save для каждого устойчивого факта',
    'обо мне, моих предпочтениях и моей работе — по одному короткому предложению на факт.',
    project
      ? 'Факты, которые касаются только этого проекта, сохраняй со scope project, остальные — global.'
      : 'Сохраняй со scope global.',
    'Не сохраняй секреты, разовые детали и то, что уже есть в памяти.',
    'Если сохранять нечего, так и скажи.',
  ].join(' ');
}

/**
 * Slash commands of the composer over the harness API, the GUI counterparts of the REPL ones:
 * state changes go through the workspace, listings are printed into the feed.
 */
export function createCommandRunner(
  api: HarnessApi,
  workspace: WorkspaceStore,
  chat: ChatStore,
  exporter: ExportStore,
  memory: MemoryStore,
  skills: SkillsStore,
): CommandRunner {
  const ws = () => workspace.getState();
  const info = (title: string, lines: readonly string[] = []) =>
    chat.getState().addInfo(title, lines);
  const fail = (title: string, lines: readonly string[] = []) =>
    chat.getState().addInfo(title, lines, 'error');

  const handlers: Record<
    string,
    (argument: string, files?: readonly string[]) => Promise<void> | void
  > = {
    '/help': () => {
      info(
        'Команды',
        SLASH_COMMANDS.map(
          (item) => `${item.name} ${item.args}`.trim().padEnd(22) + item.description,
        ).concat('@путь'.padEnd(22) + 'приложить файл проекта'),
      );
    },
    '/clear': () => ws().newSession(),
    '/fork': async (argument, files) => {
      if (argument === '') {
        fail('С чего начать новый чат? /fork <сообщение>');
        return;
      }
      await chat.getState().fork(argument, files);
    },
    '/sessions': () => ws().setPaletteOpen(true),
    '/purge': () => ws().requestPurge(),
    '/resume': (argument) => resume(argument),
    '/compact': async () => {
      const compaction = await api.session.compact();
      if (compaction.compacted) {
        chat.getState().addCompaction(compaction);
      } else {
        info('Сжимать нечего: история уже короткая');
      }
      await ws().refreshContext();
    },
    '/context': async () => {
      const usage = await api.context.usage();
      workspace.setState({ contextUsage: usage });
      info(
        `Контекст: ${numbers.format(usage.usedTokens)} из ${numbers.format(usage.budgetTokens)} токенов (${String(Math.round(usage.percent))}%)`,
      );
    },
    '/save': (argument) => chat.getState().saveAnswer(argument),
    '/export': () => {
      if (!exporter.getState().openCurrent()) {
        info('Экспортировать нечего: в сессии ещё нет сообщений');
      }
    },
    '/provider': async (argument) => {
      if (argument === '') {
        await ws().refreshProviders();
        info(
          'Провайдеры',
          ws().providers.map(
            (item) =>
              `${item.active ? '●' : '○'} ${item.provider.padEnd(14)} ${item.displayName}, ${item.available ? 'доступен' : 'недоступен'}, модель по умолчанию ${shortModelName(item.defaultModel)}`,
          ),
        );
        return;
      }
      const wanted = argument.toLowerCase();
      if (!ws().providers.some((item) => item.provider === wanted)) {
        await ws().refreshProviders();
      }
      const summary = ws().providers.find((item) => item.provider === wanted);
      if (summary === undefined) {
        fail(`Неизвестный провайдер «${argument}»`, [
          `Доступны: ${ws()
            .providers.map((item) => item.provider)
            .join(', ')}`,
          'Добавить провайдера — Настройки → Провайдеры',
        ]);
        return;
      }
      ws().requestProviderSwitch(summary.provider);
    },
    '/model': async (argument) => {
      if (argument === '') {
        await listModels('');
        return;
      }
      const { models } = await api.model.list({});
      const model = resolveModel(
        models.map((item) => item.name),
        argument,
      );
      if (model === null) {
        fail(`Модель «${argument}» не найдена или подходит к нескольким`, [
          'Список моделей — /list',
        ]);
        return;
      }
      await ws().switchModel(model);
    },
    '/list': (argument) => listModels(argument),
    '/ps': async (argument) => {
      if (ws().session?.provider !== 'ollama') {
        info('/ps работает только с ollama');
        return;
      }
      const { models } = await api.model.running(argument === '' ? {} : { prefix: argument });
      if (models.length === 0) {
        info('В памяти Ollama нет загруженных моделей');
        return;
      }
      info(
        'Загруженные модели',
        models.map(
          (item) =>
            `${shortModelName(item.name).padEnd(MODEL_NAME_LENGTH)} ${gigabytes(item.sizeBytes)}, VRAM ${gigabytes(item.vramBytes)}${item.pid === null ? '' : `, PID ${String(item.pid)}`}`,
        ),
      );
    },
    '/stop': async (argument) => {
      if (argument === '') {
        fail('Укажите модель или PID: /stop <имя|PID>');
        return;
      }
      const { name } = await api.model.stop({ target: argument });
      info(`Модель ${name} выгружена из памяти`);
    },
    '/think': async (argument) => {
      const session = ws().session;
      if (session === null) {
        return;
      }
      const value = argument.toLowerCase();
      if (value === '') {
        info(
          session.thinkingSupported
            ? `Размышления ${session.thinkingEnabled ? 'включены' : 'выключены'}`
            : `Модель ${shortModelName(session.model)} не поддерживает размышления`,
        );
      } else if (value === 'on' || value === 'off') {
        await ws().setThinking(value === 'on');
      } else {
        fail('Ожидается /think on или /think off');
      }
    },
    '/mode': async (argument) => {
      const session = ws().session;
      if (session === null) {
        return;
      }
      if (argument === '') {
        info(`Режим «${MODE_LABEL[session.mode]}»`);
        return;
      }
      const name = argument.toLowerCase();
      // `agent` is the former name of `auto`, as in the REPL.
      const mode = name === 'agent' ? 'auto' : MODES.find((item) => item === name);
      if (mode === undefined) {
        fail('Ожидается /mode plan, manual, accept-edits или auto');
        return;
      }
      if (mode !== 'chat' && isChatSession(ws())) {
        fail(`В чате режим «${MODE_LABEL[mode]}» недоступен`, [
          'Инструменты и файлы работают в сессиях проектов: начните сессию в проекте',
        ]);
        return;
      }
      await ws().setMode(mode);
    },
    '/memory': async (argument) => {
      const session = ws().session;
      if (session === null) {
        return;
      }
      const value = argument.toLowerCase();
      if (value === 'on' || value === 'off') {
        await ws().setMemory(value === 'on');
        info(`Память в этой сессии ${value === 'on' ? 'включена' : 'выключена'}`);
      } else if (value === 'export') {
        ws().setSettingsOpen(true, 'memory');
      } else if (value === '') {
        const listed = await api.memory.list({ cwd: session.cwd });
        const entries = listed.entries.filter((entry) => entry.agent === undefined);
        const state = `в этой сессии ${session.memoryEnabled ? 'включена' : 'выключена'}`;
        info(
          entries.length === 0
            ? `Память пуста, ${state}`
            : `Память (${String(entries.length)}), ${state}`,
          entries.map(
            (entry) =>
              `[${entry.shortId}] ${(entry.scope === 'project' ? 'проект' : 'общая').padEnd(7)} ${entry.text}`,
          ),
        );
      } else {
        fail('Ожидается /memory, /memory on, /memory off или /memory export');
      }
    },
    '/remember': async (argument) => {
      const project = /^--project(\s|$)/u.test(argument);
      const text = project ? argument.slice('--project'.length).trim() : argument;
      if (text === '') {
        fail('Что запомнить? /remember [--project] <текст>');
        return;
      }
      if (project && isChatSession(ws())) {
        fail('В чате нет проекта', ['Без --project факт запоминается для всех сессий']);
        return;
      }
      const cwd = ws().session?.cwd ?? null;
      const entry = await memory.getState().add(text, project ? cwd : null);
      reportMemory(entry === null ? null : `Запомнено [${entry.shortId}]: ${entry.text}`);
    },
    '/forget': async (argument) => {
      if (argument === '') {
        fail('Укажите id записи: /forget <id>; список — /memory');
        return;
      }
      const removed = await memory.getState().remove(argument);
      reportMemory(
        removed === null ? null : `Забыто: ${removed.entry?.text ?? `запись ${removed.id}`}`,
      );
    },
    '/kb': async (argument) => {
      const session = ws().session;
      if (session === null) {
        return;
      }
      const [, word = '', rest = ''] = /^(\S*)\s*(.*)$/su.exec(argument) ?? [];
      const action = word.toLowerCase();
      if (action === '') {
        await listCollections(session.cwd);
      } else if ((action === 'on' || action === 'off') && rest === '') {
        await ws().setKnowledge(action === 'on');
        info(knowledgeState());
      } else if (action === 'search' && rest !== '') {
        await searchKnowledge(rest, session.cwd);
      } else if (action === 'index' && rest !== '') {
        await knowledgeJob(`Индексирую коллекцию ${rest}…`, async () => {
          const result = await api.knowledge.index({ collection: rest, cwd: session.cwd });
          return `${result.collection}: ${result.cancelled ? 'индексация остановлена, готово' : 'проиндексировано'} документов: ${String(result.indexed)}, без изменений: ${String(result.unchanged)}`;
        });
      } else if (KB_IN_SETTINGS.includes(action)) {
        ws().setSettingsOpen(true, 'knowledge');
      } else {
        fail('Ожидается /kb, /kb on, /kb off, /kb search <запрос> или /kb index <имя>', [
          'Добавить, выгрузить, загрузить, удалить — Настройки → База знаний',
        ]);
      }
    },
    '/init': async (argument) => {
      const value = argument.toLowerCase();
      if (value === 'status') {
        await showRules();
      } else if (value !== '') {
        fail('Ожидается /init или /init status');
      } else if (isChatSession(ws())) {
        fail('/init — только в проекте', [
          'У чатов нет проекта: глобальные правила — INIT.md в папке harness (~/.harness), его правят вручную',
        ]);
      } else {
        await chat.getState().initProject();
      }
    },
    '/skills': async () => {
      await skills.getState().refresh();
      const { skills: found, error } = skills.getState();
      if (error !== null) {
        fail(`/skills: ${error}`);
        return;
      }
      if (found.length === 0) {
        info('Навыки не найдены', [
          'Навык — папка с SKILL.md в ~/.harness/skills или .harness/skills проекта',
        ]);
        return;
      }
      info(
        `Skills (${String(found.length)})`,
        found.map(
          (skill) =>
            `${`/${skill.name}`.padEnd(24)} ${(skill.source === 'project' ? 'проект' : 'общий').padEnd(7)} ${summaryOf(skill.description)}`,
        ),
      );
    },
    '/skill': async (argument, files) => {
      const call = skillCall({ name: '/skill', argument }, skills.getState().skills);
      if (call === null) {
        fail('Укажите навык: /skill <имя> [аргументы]; список — /skills');
        return;
      }
      await chat.getState().send(call.text, call.skill, files);
    },
    '/tools': async (argument) => {
      const { tools } = await api.tools.list(argument === '' ? {} : { prefix: argument });
      if (tools.length === 0) {
        info('Инструментов не найдено');
        return;
      }
      info(
        `Инструменты (${String(tools.length)})`,
        // The system name stays: `/tools <prefix>` filters by it.
        tools.map(
          (tool) =>
            `${`${toolLabel(tool.name)} (${tool.name})`.padEnd(44)} ${summaryOf(tool.description)}`,
        ),
      );
    },
  };

  function knowledgeState(): string {
    return `База знаний в этой сессии ${ws().session?.knowledgeEnabled === true ? 'включена' : 'выключена'}`;
  }

  async function listCollections(cwd: string): Promise<void> {
    const { collections } = await api.knowledge.list({ cwd });
    info(
      knowledgeState(),
      collections.length === 0
        ? ['Коллекций нет: создать — Настройки → База знаний']
        : collections.map(
            (item) =>
              `${item.name.padEnd(24)} ${(item.scope === 'project' ? 'проект' : 'общая').padEnd(7)} документов: ${numbers.format(item.documents)}${item.indexing ? ', индексируется' : ''}${item.enabled ? '' : ', поиск выключен'}`,
          ),
    );
  }

  /** `/kb search`: what the search finds, without the model. */
  async function searchKnowledge(query: string, cwd: string): Promise<void> {
    const { hits } = await api.knowledge.search({ query, cwd });
    if (hits.length === 0) {
      info('В базе знаний ничего не найдено');
      return;
    }
    info(
      `Найдено фрагментов: ${String(hits.length)}`,
      hits.flatMap((hit) => {
        const saved = sourceSession(hit.source, ws().sessionsByCwd, ws().prefs.titles);
        return [
          `${hit.score.toFixed(2)} [${hit.collection}] ${saved?.title ?? hit.source}:${String(hit.startLine)}-${String(hit.endLine)}`,
          `     ${cut(hit.text.replace(/\s+/gu, ' ').trim(), EXCERPT_LENGTH)}`,
        ];
      }),
    );
  }

  /** Reports a long job over the feed: the user may open another session meanwhile. */
  async function knowledgeJob(started: string, job: () => Promise<string>): Promise<void> {
    const notify = (notice: ChatNotice) => chat.getState().notify(notice);
    notify({ tone: 'info', text: started });
    try {
      notify({ tone: 'info', text: await job() });
    } catch (error) {
      notify({ tone: 'error', text: `База знаний: ${describe(error)}` });
    }
  }

  /** `/init status`: the rules files in the prompt of the session. */
  async function showRules(): Promise<void> {
    const usage = await api.context.usage();
    workspace.setState({ contextUsage: usage });
    if (usage.instructions.length === 0) {
      info(
        'Правил нет: INIT.md не найден',
        isChatSession(ws())
          ? ['Глобальные правила — INIT.md в папке harness (~/.harness)']
          : ['Создать INIT.md проекта — /init'],
      );
      return;
    }
    info(
      `Правила (${String(usage.instructions.length)})`,
      usage.instructions.map(
        (file) =>
          `${(file.scope === 'project' ? 'проект' : 'общие').padEnd(7)} ${file.path} — ${numbers.format(file.chars)} симв.${file.truncated ? ', обрезан по лимиту' : ''}`,
      ),
    );
  }

  /** Calls the skill a slash input names, listing the skills again when it is not known yet. */
  async function callSkill(input: SlashInput, files?: readonly string[]): Promise<boolean> {
    let call = skillCall(input, skills.getState().skills);
    if (call === null) {
      await skills.getState().refresh();
      call = skillCall(input, skills.getState().skills);
    }
    if (call === null) {
      return false;
    }
    await chat.getState().send(call.text, call.skill, files);
    return true;
  }

  /** Reports a change of the memory store, or the error it kept. */
  function reportMemory(done: string | null): void {
    if (done !== null) {
      info(done);
      return;
    }
    const error = memory.getState().error;
    memory.getState().dismissError();
    fail(error ?? 'Память не изменилась');
  }

  async function listModels(prefix: string): Promise<void> {
    const { models } = await api.model.list(prefix === '' ? {} : { prefix });
    const current = ws().session?.model;
    if (models.length === 0) {
      info('Моделей не найдено');
      return;
    }
    info(
      `Модели ${ws().session?.provider ?? ''}`.trim(),
      models.map((model) => {
        const traits = [
          model.parameterSize,
          model.quantization,
          model.toolsSupported ? 'tools' : '',
          model.thinkingSupported ? 'thinking' : '',
        ].filter((trait) => trait !== '');
        return `${model.name === current ? '●' : '○'} ${shortModelName(model.name).padEnd(MODEL_NAME_LENGTH)} ${traits.join(', ')}`;
      }),
    );
  }

  async function resume(argument: string): Promise<void> {
    await ws().refreshSessions();
    const cwd = contextCwd(ws());
    if (cwd === null) {
      return;
    }
    const sessions = contextSessions(ws());
    const session = ws().session;
    if (argument === '') {
      const latest = sessions.find((item) => item.sessionId !== session?.sessionId);
      if (latest === undefined) {
        info(
          isChatContext(ws())
            ? 'Других сохранённых чатов нет'
            : 'Других сохранённых сессий в проекте нет',
        );
        return;
      }
      await ws().resumeSession(latest.sessionId, cwd);
      return;
    }
    const matches = sessions.filter((item) => item.sessionId.startsWith(argument));
    if (matches.length === 1 && matches[0] !== undefined) {
      await ws().resumeSession(matches[0].sessionId, cwd);
    } else if (matches.length === 0) {
      fail(`Сессия «${argument}» не найдена`);
    } else {
      fail(
        `Под «${argument}» подходит несколько сессий`,
        matches.map((item) => `${item.sessionId}  ${item.title}`),
      );
    }
  }

  return {
    async run(input, files) {
      const { name, argument } = input;
      try {
        const handler = handlers[name];
        if (handler !== undefined) {
          await handler(argument, files);
        } else if (!(await callSkill(input, files))) {
          fail(`Неизвестная команда ${name}`, ['Список команд — /help, навыки — /skills']);
        }
      } catch (error) {
        fail(`${name}: ${describe(error)}`);
      }
    },

    async initProject(project) {
      if (chat.getState().activeKey !== null) {
        chat.getState().notify({ tone: 'error', text: 'Дождитесь конца хода' });
        return;
      }
      try {
        if (ws().session?.cwd !== project) {
          await ws().newProjectSession(project);
        }
        if (ws().session?.cwd === project) {
          await chat.getState().initProject();
        }
      } catch (error) {
        fail(`/init: ${describe(error)}`);
      }
    },

    async rememberSession(sessionId, cwd) {
      if (chat.getState().activeKey !== null) {
        chat.getState().notify({ tone: 'error', text: 'Дождитесь конца хода' });
        return;
      }
      try {
        await ws().resumeSession(sessionId, cwd);
        const session = ws().session;
        if (session?.sessionId !== sessionId || session.cwd !== cwd) {
          return;
        }
        if (!session.toolsSupported) {
          fail('Запомнить: модель не умеет вызывать инструменты', [
            `${session.model} не может вызвать memory_save; выберите модель с поддержкой tools`,
          ]);
          return;
        }
        if (!session.memoryEnabled) {
          await ws().setMemory(true);
        }
        await chat.getState().send(rememberPrompt(!isChatSession(ws())));
      } catch (error) {
        fail(`Запомнить: ${describe(error)}`);
      }
    },

    async addSessionToKnowledge(sessionId) {
      await knowledgeJob('Добавляю сессию в базу знаний…', async () => {
        const { collection } = await api.knowledge.addSession({ sessionId });
        return `Сессия в базе знаний, коллекция ${collection}`;
      });
    },
  };
}

function gigabytes(bytes: number): string {
  return `${(bytes / 1024 ** 3).toLocaleString('ru-RU', { maximumFractionDigits: 1 })} ГБ`;
}

const DESCRIPTION_LENGTH = 80;
const EXCERPT_LENGTH = 160;

/** First sentence of a tool description, cut to fit one line of the feed. */
function summaryOf(text: string): string {
  const line = (text.split('\n', 1)[0] ?? '').split(/(?<=\.)\s/u, 1)[0] ?? '';
  return cut(line, DESCRIPTION_LENGTH);
}

function cut(text: string, length: number): string {
  return text.length > length ? `${text.slice(0, length - 1)}…` : text;
}

function describe(error: unknown): string {
  if (isHarnessFailure(error)) {
    return error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
