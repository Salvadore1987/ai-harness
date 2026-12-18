/** A slash command of the composer, the GUI counterpart of a REPL command. */
export interface SlashCommand {
  name: string;
  /** Argument syntax as in the REPL help, e.g. `[chat|agent]`. */
  args: string;
  description: string;
  /** The command cannot run without an argument: picking it only inserts `/name `. */
  argumentRequired: boolean;
}

/** Commands of the REPL (`SlashCommandDispatcher`) without `/exit`, in the same order. */
export const SLASH_COMMANDS: readonly SlashCommand[] = [
  command('/help', '', 'список команд'),
  command('/clear', '', 'новая сессия; текущая сохраняется'),
  command('/sessions', '', 'сохранённые сессии проекта'),
  command('/purge', '', 'удалить сессии проекта, кроме текущей'),
  command('/resume', '[id]', 'продолжить сессию; без id — последнюю'),
  command('/compact', '', 'сжать историю: старая часть заменяется сводкой'),
  command('/context', '', 'сколько контекста занято'),
  command('/save', '[файл]', 'сохранить последний ответ в файл'),
  command('/export', '', 'выгрузить сессию в Markdown или PDF'),
  command('/provider', '[имя]', 'ollama или anthropic, в новой сессии; без имени — список'),
  command('/model', '[имя]', 'сменить модель; без имени — список'),
  command('/list', '[префикс]', 'модели текущего провайдера'),
  command('/ps', '[префикс]', 'модели, загруженные в память Ollama'),
  command('/stop', '<имя|PID>', 'выгрузить модель из памяти Ollama', true),
  command('/think', '[on|off]', 'режим размышлений; без аргумента — текущее состояние'),
  command('/mode', '[chat|agent]', 'chat — без инструментов, agent — модель читает файлы'),
  command('/tools', '[префикс]', 'инструменты агента'),
  command('/memory', '[on|off|export]', 'память сессии; on/off — включить или выключить'),
  command('/remember', '[--project] <текст>', 'запомнить факт; --project — для проекта', true),
  command('/forget', '<id>', 'удалить запись памяти', true),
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
