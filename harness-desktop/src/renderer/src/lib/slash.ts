import type { SkillSummary } from '@shared/protocol';

/** A slash command of the composer, the GUI counterpart of a REPL command. */
export interface SlashCommand {
  name: string;
  /** Argument syntax as in the REPL help, e.g. `[on|off]`. */
  args: string;
  description: string;
  /** The command cannot run without an argument: picking it only inserts `/name `. */
  argumentRequired: boolean;
}

/**
 * Commands of the REPL (`SlashCommandDispatcher`) without `/exit`, in the same order, and `/fork`,
 * which only the app has.
 */
export const SLASH_COMMANDS: readonly SlashCommand[] = [
  command('/help', '', 'список команд'),
  command('/clear', '', 'новая сессия; текущая сохраняется'),
  command('/fork', '<сообщение>', 'новый чат с этим сообщением; текущий сохраняется', true),
  command('/sessions', '', 'сохранённые сессии проекта'),
  command('/purge', '', 'удалить сессии проекта, кроме текущей'),
  command('/resume', '[id]', 'продолжить сессию; без id — последнюю'),
  command('/compact', '', 'сжать историю: старая часть заменяется сводкой'),
  command('/context', '', 'сколько контекста занято'),
  command('/save', '[файл]', 'сохранить последний ответ в файл'),
  command('/export', '', 'выгрузить сессию в Markdown или PDF'),
  command('/provider', '[id]', 'провайдер по id, в новой сессии; без id — список'),
  command('/model', '[имя]', 'сменить модель; без имени — список'),
  command('/list', '[префикс]', 'модели текущего провайдера'),
  command('/ps', '[префикс]', 'модели, загруженные в память Ollama'),
  command('/stop', '<имя|PID>', 'выгрузить модель из памяти Ollama', true),
  command('/think', '[on|off]', 'режим размышлений; без аргумента — текущее состояние'),
  command(
    '/mode',
    '[plan|manual|accept-edits|auto]',
    'что модель делает без вопроса; без аргумента — текущий режим',
  ),
  command('/tools', '[префикс]', 'инструменты агента'),
  command(
    '/init',
    '[status]',
    'создать или дополнить INIT.md проекта; status — действующие правила',
  ),
  command('/skills', '', 'skills сессии: глобальные и проекта'),
  command('/skill', '<имя> [аргументы]', 'вызвать skill, даже если имя занято командой', true),
  command('/memory', '[on|off|export]', 'память сессии; on/off — включить или выключить'),
  command('/remember', '[--project] <текст>', 'запомнить факт; --project — для проекта', true),
  command('/forget', '<id>', 'удалить запись памяти', true),
  command(
    '/kb',
    '[on|off|search <запрос>|index <имя>]',
    'база знаний: коллекции, поиск, индексация; on/off — для сессии',
  ),
];

function command(
  name: string,
  args: string,
  description: string,
  argumentRequired = false,
): SlashCommand {
  return { name, args, description, argumentRequired };
}

/** The command name being typed (`/mo`), or `null` once there is a space or the text is no command. */
export function slashPrefix(text: string): string | null {
  return /^\/\S*$/u.test(text) ? text : null;
}

/** Commands whose name starts with the typed prefix. */
export function matchCommands(prefix: string): SlashCommand[] {
  const lower = prefix.toLowerCase();
  return SLASH_COMMANDS.filter((item) => item.name.startsWith(lower));
}

export interface SlashInput {
  name: string;
  /** Text after the name, trimmed; `''` when there is none. */
  argument: string;
}

/** Splits a message that starts with `/` into the command and its argument; otherwise `null`. */
export function parseSlash(text: string): SlashInput | null {
  const trimmed = text.trim();
  if (!trimmed.startsWith('/')) {
    return null;
  }
  const space = trimmed.search(/\s/u);
  return space < 0
    ? { name: trimmed.toLowerCase(), argument: '' }
    : { name: trimmed.slice(0, space).toLowerCase(), argument: trimmed.slice(space + 1).trim() };
}

const BUILTIN = new Set(SLASH_COMMANDS.map((item) => item.name));

/** A built-in command takes the name: its skill is called with `/skill <name>` instead. */
export function isBuiltinCommand(name: string): boolean {
  return BUILTIN.has(name.toLowerCase());
}

/** Skills that `/<name>` calls (no built-in of that name) whose command starts with the prefix. */
export function matchSkills(prefix: string, skills: readonly SkillSummary[]): SkillSummary[] {
  const lower = prefix.toLowerCase();
  return skills.filter((skill) => {
    const name = `/${skill.name}`;
    return name.startsWith(lower) && !isBuiltinCommand(name);
  });
}

export interface SkillCall {
  skill: string;
  /** Arguments of the call, sent as the text of the turn; may be `''`. */
  text: string;
}

/**
 * The skill a slash input calls: `/skill <name> [arguments]`, or `/<name> [arguments]` for a
 * skill the session sees when no built-in command has that name; otherwise `null`.
 */
export function skillCall(input: SlashInput, skills: readonly SkillSummary[]): SkillCall | null {
  if (input.name === '/skill') {
    const space = input.argument.search(/\s/u);
    const skill = space < 0 ? input.argument : input.argument.slice(0, space);
    const text = space < 0 ? '' : input.argument.slice(space + 1).trim();
    return skill === '' ? null : { skill: skill.toLowerCase(), text };
  }
  if (isBuiltinCommand(input.name)) {
    return null;
  }
  const name = input.name.slice(1);
  return skills.some((skill) => skill.name === name) ? { skill: name, text: input.argument } : null;
}
