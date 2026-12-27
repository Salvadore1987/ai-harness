import type {
  Compaction,
  HistoryMessage,
  MemoryEntry,
  NotificationMap,
  TurnStatus,
  WorkflowToolResult,
} from '@shared/protocol';

/** Where an assistant turn is: still streaming or how it ended. */
export type TurnPhase = 'streaming' | TurnStatus | 'failed';

export interface ToolOutcome {
  ok: boolean;
  output: string;
  truncated: boolean;
  /** `null` for results restored from history. */
  durationMs: number | null;
  /** Unified diff of `edit_file`. */
  diff: string | null;
}

export interface ToolBlock {
  type: 'tool';
  callId: string;
  name: string;
  /** JSON-encoded arguments. */
  arguments: string;
  /** `null` while the tool runs. */
  result: ToolOutcome | null;
  /** For `agent_run` of a turn seen live; the record of a stored one is loaded when asked for. */
  agent?: AgentWork;
}

/** What the agent of an `agent_run` call does. */
export interface AgentWork {
  blocks: AssistantBlock[];
  /** Agent that changes files now, while this one waits to change them. */
  writer: string | null;
}

export interface TextBlock {
  type: 'text' | 'thinking';
  text: string;
}

/** The model saved or forgot a memory entry during the turn (`memory.changed`). */
export interface MemoryBlock {
  type: 'memory';
  action: 'saved' | 'forgotten';
  entry: MemoryEntry;
}

export type AssistantBlock = TextBlock | ToolBlock | MemoryBlock;

/** What a user entry asked the harness for, so that the answer can be asked again. */
export type TurnRequest =
  /** `turn.send`; with a skill, `text` holds the arguments of the call. `files` are paths. */
  | { kind: 'message'; text: string; skill: string | null; files?: readonly string[] }
  /** `project.init`. */
  | { kind: 'init' };

export interface UserEntry {
  kind: 'user';
  key: string;
  /** As shown in the feed: the message, or the command (`/init`, `/<skill> …`). */
  text: string;
  /** Names of the files attached to the message, without the ones its `@path` names. */
  files?: readonly string[];
  /** Absent for a plain message of `text`, as the history restores it. */
  request?: TurnRequest;
}

export interface AssistantEntry {
  kind: 'assistant';
  key: string;
  /** `null` until the harness names the turn; always `null` for history. */
  turnId: string | null;
  /** Thinking, text and tool calls in the order they arrived. */
  blocks: AssistantBlock[];
  phase: TurnPhase;
  error: string | null;
  /** ISO time the turn ended; `null` while streaming and for history. */
  finishedAt: string | null;
  durationMs: number | null;
}

export interface CompactionEntry {
  kind: 'compaction';
  key: string;
  compaction: Compaction;
}

/** Output of a slash command: shown in the feed like the REPL prints it, never stored. */
export interface InfoEntry {
  kind: 'info';
  key: string;
  tone: 'info' | 'error';
  title: string;
  lines: string[];
}

export type ChatEntry = UserEntry | AssistantEntry | CompactionEntry | InfoEntry;

/** Appends a streamed fragment, merging it into the last block of the same type. */
export function appendText(
  blocks: readonly AssistantBlock[],
  type: TextBlock['type'],
  text: string,
): AssistantBlock[] {
  if (text === '') {
    return [...blocks];
  }
  const last = blocks.at(-1);
  if (last !== undefined && last.type === type) {
    return [...blocks.slice(0, -1), { type, text: last.text + text }];
  }
  return [...blocks, { type, text }];
}

export function appendToolCall(
  blocks: readonly AssistantBlock[],
  call: Omit<ToolBlock, 'type' | 'result'>,
): AssistantBlock[] {
  return [...blocks, { type: 'tool', ...call, result: null }];
}

export function outcomeOf(
  result: NotificationMap['turn.toolResult'] | WorkflowToolResult,
): ToolOutcome {
  return {
    ok: result.ok,
    output: result.output,
    truncated: result.truncated,
    durationMs: result.durationMs,
    diff: result.diff ?? null,
  };
}

/** Attaches a result to its call; a result without a known call gets a card of its own. */
export function applyToolResult(
  blocks: readonly AssistantBlock[],
  callId: string,
  name: string,
  outcome: ToolOutcome,
): AssistantBlock[] {
  const index = blocks.findIndex(
    (block) => block.type === 'tool' && block.callId === callId && block.result === null,
  );
  if (index === -1) {
    return [...blocks, { type: 'tool', callId, name, arguments: '{}', result: outcome }];
  }
  return blocks.map((block, i) =>
    i === index && block.type === 'tool' ? settled(block, outcome) : block,
  );
}

/** Changes the work of the agent a running `agent_run` call started, at any depth. */
export function changeAgent(
  blocks: readonly AssistantBlock[],
  subagentId: string,
  change: (work: AgentWork) => AgentWork,
): AssistantBlock[] {
  return blocks.map((block) => {
    if (block.type !== 'tool' || block.agent === undefined || block.result !== null) {
      return block;
    }
    const agent =
      block.callId === subagentId
        ? change(block.agent)
        : { ...block.agent, blocks: changeAgent(block.agent.blocks, subagentId, change) };
    return { ...block, agent };
  });
}

/** Tools still running when the turn ended never get a result: mark them failed. */
export function settleTools(blocks: readonly AssistantBlock[]): AssistantBlock[] {
  return blocks.map((block) =>
    block.type === 'tool' && block.result === null
      ? settled(block, { ok: false, output: '', truncated: false, durationMs: null, diff: null })
      : block,
  );
}

/** A call with its result; nothing its agent started runs any more. */
function settled(block: ToolBlock, result: ToolOutcome): ToolBlock {
  return block.agent === undefined
    ? { ...block, result }
    : { ...block, result, agent: { ...block.agent, blocks: settleTools(block.agent.blocks) } };
}

/**
 * Restores the chat from stored history: each user message starts a turn, the assistant
 * messages and tool results after it form one assistant entry. A stopped or interrupted turn
 * ends as it did live: the status of its last assistant message is the phase of the entry.
 */
export function historyToEntries(messages: readonly HistoryMessage[]): ChatEntry[] {
  const entries: ChatEntry[] = [];
  let assistant: AssistantEntry | null = null;

  const flush = () => {
    if (assistant !== null) {
      entries.push(assistant);
      assistant = null;
    }
  };
  const current = (): AssistantEntry => {
    assistant ??= {
      kind: 'assistant',
      key: `history-${String(entries.length)}`,
      turnId: null,
      blocks: [],
      phase: 'completed',
      error: null,
      finishedAt: null,
      durationMs: null,
    };
    return assistant;
  };

  for (const message of messages) {
    if (message.role === 'user') {
      flush();
      entries.push({
        kind: 'user',
        key: `history-${String(entries.length)}`,
        ...splitFiles(message.content),
      });
    } else if (message.role === 'assistant') {
      const entry = current();
      let blocks = appendText(entry.blocks, 'text', separated(entry.blocks, message.content));
      for (const call of message.toolCalls) {
        blocks = appendToolCall(blocks, call);
      }
      entry.blocks = blocks;
      if (message.status !== null && message.status !== 'completed') {
        entry.phase = message.status;
      }
    } else {
      // The duration is not stored.
      const entry = current();
      const name = message.toolName ?? '';
      entry.blocks = applyToolResult(entry.blocks, message.toolCallId ?? '', name, {
        ok: !message.toolError,
        truncated: false,
        durationMs: null,
        ...splitEditOutput(name, message.content),
      });
    }
  }
  flush();
  return entries;
}

const FILE_BLOCK = '\n\n<file path="';

/**
 * A message as the user wrote it. The harness stores the attached files as `<file>` blocks after
 * the text (`FileMentionExpander`): the feed shows their names, a retry sends the stored text.
 */
export function splitFiles(content: string): Pick<UserEntry, 'text' | 'files' | 'request'> {
  const start = content.indexOf(FILE_BLOCK);
  if (start === -1) {
    return { text: content };
  }
  const text = content.slice(0, start);
  const files = [...content.slice(start).matchAll(/\n\n<file path="([^"\n]*)">\n/gu)]
    .map((match) => match[1] ?? '')
    .filter((name) => !text.includes(`@${name}`));
  return { text, files, request: { kind: 'message', text: content, skill: null } };
}

/** The stored work of an agent as one feed; the task it starts with is shown by the card. */
export function historyToWork(messages: readonly HistoryMessage[]): AssistantBlock[] {
  return settleTools(
    historyToEntries(messages).flatMap((entry) => (entry.kind === 'assistant' ? entry.blocks : [])),
  );
}

/**
 * `edit_file` returns `Edited <path>` and the diff in one text; the live notification sends them
 * apart, history keeps them together.
 */
export function splitEditOutput(
  name: string,
  output: string,
): { output: string; diff: string | null } {
  const newline = output.indexOf('\n');
  if (name !== 'edit_file' || !output.startsWith('Edited ') || newline === -1) {
    return { output, diff: null };
  }
  const diff = output.slice(newline + 1);
  return { output: output.slice(0, newline), diff: diff.trim() === '' ? null : diff };
}

/** Text of two assistant messages in a row reads as two paragraphs. */
function separated(blocks: readonly AssistantBlock[], text: string): string {
  const last = blocks.at(-1);
  return last?.type === 'text' && text !== '' ? `\n\n${text}` : text;
}

/** The answer as the user reads it: the text blocks, without thinking and tools. */
export function answerText(entry: AssistantEntry): string {
  return entry.blocks
    .filter((block): block is TextBlock => block.type === 'text')
    .map((block) => block.text.trim())
    .filter((text) => text !== '')
    .join('\n\n');
}

/** The request an assistant entry answers: that of the nearest user entry before it. */
export function requestOf(entries: readonly ChatEntry[], key: string): TurnRequest | null {
  const index = entries.findIndex((entry) => entry.key === key);
  for (let i = index - 1; i >= 0; i--) {
    const entry = entries[i];
    if (entry?.kind === 'user') {
      return entry.request ?? { kind: 'message', text: entry.text, skill: null };
    }
  }
  return null;
}

/** Key of the last assistant entry: only its answer can be saved, `answer.save` takes the latest. */
export function lastAssistantKey(entries: readonly ChatEntry[]): string | null {
  for (let i = entries.length - 1; i >= 0; i--) {
    const entry = entries[i];
    if (entry?.kind === 'assistant') {
      return entry.key;
    }
  }
  return null;
}
