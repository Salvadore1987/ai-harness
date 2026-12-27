/** Presentation of tool calls: icon kind, title, the argument worth showing, diff lines. */

export type ToolKind =
  'read' | 'write' | 'edit' | 'list' | 'search' | 'command' | 'fetch' | 'save' | 'mcp' | 'other';

const KINDS: Readonly<Record<string, ToolKind>> = {
  read_file: 'read',
  write_file: 'write',
  edit_file: 'edit',
  list_dir: 'list',
  glob: 'search',
  grep: 'search',
  run_command: 'command',
  http_fetch: 'fetch',
  save_answer: 'save',
  knowledge_search: 'search',
};

export function toolKind(name: string): ToolKind {
  return KINDS[name] ?? (name.startsWith('mcp__') ? 'mcp' : 'other');
}

/** `mcp__github__create_issue` → `github · create_issue`; built-in names stay as they are. */
export function toolTitle(name: string): string {
  if (!name.startsWith('mcp__')) {
    return name;
  }
  const rest = name.slice('mcp__'.length);
  const split = rest.indexOf('__');
  return split === -1 ? rest : `${rest.slice(0, split)} · ${rest.slice(split + 2)}`;
}

const LABELS: Readonly<Record<string, string>> = {
  read_file: 'Чтение файлов',
  write_file: 'Запись файлов',
  edit_file: 'Правка файлов',
  list_dir: 'Список папки',
  glob: 'Поиск файлов по маске',
  grep: 'Поиск по содержимому',
  run_command: 'Выполнение команд',
  http_fetch: 'Загрузка веб-страниц',
  save_answer: 'Сохранение ответа в файл',
  memory_save: 'Запись в память',
  memory_forget: 'Удаление из памяти',
  skill: 'Загрузка навыка',
  knowledge_search: 'Поиск по базе знаний',
  chat_create: 'Создание чата',
  agent_run: 'Запуск агента',
  agent_create: 'Создание агента',
  present_plan: 'Показ плана',
  workflow_outcome: 'Выбор исхода',
};

const GROUPS: readonly { title: string; names: readonly string[] }[] = [
  {
    title: 'Файлы',
    names: ['read_file', 'edit_file', 'write_file', 'list_dir', 'glob', 'grep', 'save_answer'],
  },
  { title: 'Команды и сеть', names: ['run_command', 'http_fetch'] },
  { title: 'Память и знания', names: ['memory_save', 'memory_forget', 'knowledge_search'] },
];

/** Built-in tools by what they work with; the rest steer the agent itself. */
export function groupTools<T extends { name: string }>(
  tools: readonly T[],
): { title: string; tools: T[] }[] {
  const named = GROUPS.flatMap((group) => group.names);
  return [
    ...GROUPS.map(({ title, names }) => ({
      title,
      tools: tools.filter((tool) => names.includes(tool.name)),
    })),
    { title: 'Агент', tools: tools.filter((tool) => !named.includes(tool.name)) },
  ].filter((group) => group.tools.length > 0);
}

/** Tools that only read; as `ReadingTools` on the server. */
const READ_TOOLS = new Set([
  'read_file',
  'list_dir',
  'glob',
  'grep',
  'http_fetch',
  'skill',
  'knowledge_search',
]);

/**
 * A tool that may change files or run commands: any but the reading ones, MCP tools included, as
 * nothing tells what they do. The same rule as `WorkflowNode.changingTools` on the server.
 */
export function changesFiles(name: string): boolean {
  return !READ_TOOLS.has(name);
}

/** Name a person reads: `Чтение файлов` for `read_file`; MCP and unknown tools as `toolTitle`. */
export function toolLabel(name: string): string {
  return LABELS[name] ?? toolTitle(name);
}

/** Name of the tool that loads a skill (`LoadSkillQuery.TOOL_NAME`); shown as a notice. */
export const SKILL_TOOL = 'skill';

/** Skill a `skill` call loads, from its arguments; `''` when they cannot be read. */
export function skillName(argumentsJson: string): string {
  const name = parseArguments(argumentsJson)?.['name'];
  return typeof name === 'string' ? name.trim() : '';
}

/** Name of the tool that asks for a new chat (`TurnOutputPort.CREATE_CHAT_TOOL`). */
export const CREATE_CHAT_TOOL = 'chat_create';

/** First message of the chat a `chat_create` call asks for; `''` when it cannot be read. */
export function chatMessage(argumentsJson: string): string {
  const message = parseArguments(argumentsJson)?.['message'];
  return typeof message === 'string' ? message.trim() : '';
}

/** Name of the tool that runs an agent (`RunSubAgentUseCase.TOOL_NAME`). */
export const AGENT_TOOL = 'agent_run';

/** Agent and task of an `agent_run` call; `''` for what cannot be read. */
export function agentCall(argumentsJson: string): { agent: string; task: string } {
  const { agent, task } = parseArguments(argumentsJson) ?? {};
  return {
    agent: typeof agent === 'string' ? agent : '',
    task: typeof task === 'string' ? task : '',
  };
}

/** The line `RunSubAgentService` ends the answer of an agent with. */
const AGENT_TOTALS = /\n\n\[[^\n]*: (\d+) prompt tokens, (\d+) completion tokens, (\d+) s\]\s*$/;

/** The answer of an agent apart from its totals; `totals` is `null` for a failed or cut one. */
export function agentAnswer(output: string): {
  answer: string;
  totals: { promptTokens: number; completionTokens: number; durationMs: number } | null;
} {
  const match = AGENT_TOTALS.exec(output);
  return match === null
    ? { answer: output, totals: null }
    : {
        answer: output.slice(0, match.index),
        totals: {
          promptTokens: Number(match[1]),
          completionTokens: Number(match[2]),
          durationMs: Number(match[3]) * 1000,
        },
      };
}

/** Arguments that say what a call is about, in order of preference. */
const MAIN_ARGUMENTS = ['path', 'command', 'pattern', 'url', 'query', 'file', 'directory', 'dir'];
const MAX_ARGUMENT = 120;

/** The one argument shown on a collapsed card: a path, a command, a pattern… */
export function mainArgument(argumentsJson: string): string {
  const parsed = parseArguments(argumentsJson);
  if (parsed === null) {
    return '';
  }
  const preferred = MAIN_ARGUMENTS.map((key) => parsed[key]).find(
    (value) => typeof value === 'string' && value.trim() !== '',
  );
  const value =
    preferred ??
    Object.values(parsed).find((item) => typeof item === 'string' && item.trim() !== '');
  if (typeof value !== 'string') {
    return '';
  }
  const line = value.replace(/\s+/g, ' ').trim();
  return line.length > MAX_ARGUMENT ? `${line.slice(0, MAX_ARGUMENT - 1)}…` : line;
}

/** Arguments for the expanded card: indented JSON, or the raw text if it is not JSON. */
export function formatArguments(argumentsJson: string): string {
  const parsed = parseArguments(argumentsJson);
  if (parsed === null) {
    return argumentsJson;
  }
  return Object.keys(parsed).length === 0 ? '' : JSON.stringify(parsed, null, 2);
}

export function parseArguments(argumentsJson: string): Record<string, unknown> | null {
  try {
    const value: unknown = JSON.parse(argumentsJson);
    return typeof value === 'object' && value !== null && !Array.isArray(value)
      ? (value as Record<string, unknown>)
      : null;
  } catch {
    return null;
  }
}

export type DiffLineKind = 'meta' | 'hunk' | 'add' | 'del' | 'context';

export interface DiffLine {
  kind: DiffLineKind;
  text: string;
}

export function diffLines(diff: string): DiffLine[] {
  const lines = diff.replace(/\n$/, '').split('\n');
  return lines.map((text) => ({ kind: diffLineKind(text), text }));
}

function diffLineKind(line: string): DiffLineKind {
  if (line.startsWith('+++') || line.startsWith('---')) {
    return 'meta';
  }
  if (line.startsWith('@@')) {
    return 'hunk';
  }
  if (line.startsWith('+')) {
    return 'add';
  }
  if (line.startsWith('-')) {
    return 'del';
  }
  return 'context';
}

/** Counts of added and removed lines, as shown on an `edit_file` card. */
export function diffStats(diff: string): { added: number; removed: number } {
  let added = 0;
  let removed = 0;
  for (const line of diffLines(diff)) {
    if (line.kind === 'add') {
      added++;
    } else if (line.kind === 'del') {
      removed++;
    }
  }
  return { added, removed };
}

const seconds = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 1 });

/** `850 мс`, `12,3 с`, `2 мин 5 с`. */
export function formatDuration(ms: number): string {
  if (ms < 1000) {
    return `${String(Math.max(0, Math.round(ms)))} мс`;
  }
  if (ms < 60_000) {
    return `${seconds.format(ms / 1000)} с`;
  }
  const total = Math.round(ms / 1000);
  const rest = total % 60;
  const minutes = `${String(Math.floor(total / 60))} мин`;
  return rest === 0 ? minutes : `${minutes} ${String(rest)} с`;
}
