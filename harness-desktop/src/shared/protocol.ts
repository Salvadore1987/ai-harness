/**
 * Harness stdio JSON-RPC protocol, version 2 (docs/desktop-plan.md#протокол, ADR-007,
 * docs/assistant-context-plan.md#изменения-протокола).
 * Shared by main, preload and renderer. The Java side mirrors these types as records in
 * harness-infrastructure/.../in/rpc/dto.
 */

export const PROTOCOL_VERSION = '2';

/** Major part of a protocol version: the client and the harness must agree on it. */
export function protocolMajor(version: string): string {
  return version.split('.')[0] ?? version;
}

export type Provider = 'ollama' | 'anthropic';
export type Mode = 'chat' | 'agent';

export interface SessionState {
  sessionId: string | null;
  title: string | null;
  cwd: string;
  provider: Provider;
  model: string;
  mode: Mode;
  thinkingEnabled: boolean;
  thinkingSupported: boolean;
  toolsSupported: boolean;
  /** The session sees the long-term memory and offers the model the memory tools. */
  memoryEnabled: boolean;
}

export type MemoryScope = 'global' | 'project';

/** An entry of the long-term memory (`~/.harness/memory.jsonl`). */
export interface MemoryEntry {
  id: string;
  /** Short form of the id, accepted wherever the id is. */
  shortId: string;
  scope: MemoryScope;
  /** Project folder of a project entry; `null` for a global one. */
  project: string | null;
  text: string;
  createdAt: string;
  updatedAt: string;
}

export interface MemoryExport {
  markdown: string;
  path: string | null;
}

export interface SessionSummary {
  sessionId: string;
  title: string;
  provider: Provider;
  model: string;
  createdAt: string;
  messageCount: number;
}

export interface ProviderSummary {
  provider: Provider;
  available: boolean;
  active: boolean;
  defaultModel: string;
}

export interface ModelSummary {
  name: string;
  parameterSize: string;
  quantization: string;
  thinkingSupported: boolean;
  toolsSupported: boolean;
  pid: number | null;
}

export interface RunningModel {
  name: string;
  sizeBytes: number;
  vramBytes: number;
  contextLength: number | null;
  expiresAt: string | null;
  pid: number | null;
}

export interface ToolSummary {
  name: string;
  description: string;
  source: 'builtin' | 'mcp';
  server: string | null;
}

export interface Compaction {
  compacted: boolean;
  summarized: boolean;
  tokensBefore: number;
  tokensAfter: number;
}

export interface ToolCall {
  callId: string;
  name: string;
  /** JSON-encoded arguments. */
  arguments: string;
}

export interface HistoryMessage {
  role: 'user' | 'assistant' | 'tool_result';
  content: string;
  toolCalls: ToolCall[];
  toolCallId: string | null;
  toolName: string | null;
}

export interface InitializeResult {
  protocolVersion: string;
  harnessVersion: string;
  providers: ProviderSummary[];
  state: SessionState;
}

/** Params of `session.export`; absent flags take the harness defaults. */
export interface SessionExportParams {
  /** Stored session to export; the current one when absent. */
  sessionId?: string;
  /** File for the harness to write; the desktop writes the file itself and leaves it out. */
  path?: string;
  /** Reasoning of the answers; off by default. */
  includeThinking?: boolean;
  /** Tool calls as a folded list; on by default. */
  includeTools?: boolean;
  /** Memory the session sees; off by default. */
  includeMemory?: boolean;
}

export interface SessionExport {
  markdown: string;
  /** File the harness wrote, `null` without `path`. */
  path: string | null;
}

/** Part of the request in `context.usage`, in the order of the system prompt. */
export type ContextSectionKind = 'base' | 'instructions' | 'skills' | 'memory' | 'history';

export interface ContextSection {
  kind: ContextSectionKind;
  /** Estimated tokens. */
  tokens: number;
}

/** An `INIT.md` file in the system prompt. */
export interface InstructionFile {
  /** `global` — `~/.harness/INIT.md`, `project` — `INIT.md` of the session folder. */
  scope: 'global' | 'project';
  path: string;
  /** Length of the file text. */
  chars: number;
  /** The text was cut to fit `harness.instructions.max-chars`. */
  truncated: boolean;
}

export interface ContextUsage {
  usedTokens: number;
  budgetTokens: number;
  percent: number;
  sections: ContextSection[];
  instructions: InstructionFile[];
}

/** How `project.init` went: an agent turn, a template, or an existing file left as it was. */
export type InitOutcome = 'agent_turn' | 'template_created' | 'file_kept';

export interface ProjectInitResult {
  /** The agent turn writing `INIT.md`; `null` when the model has no tools and no turn runs. */
  turnId: string | null;
  outcome: InitOutcome;
  /** Absolute path of the project `INIT.md`. */
  path: string;
}

/** A skill: `<folder>/SKILL.md` in `~/.harness/skills` or `.harness/skills` of the project. */
export interface SkillSummary {
  /** Name, also the command `/<name>`. */
  name: string;
  description: string;
  /** A project skill replaces a global one with its name. */
  source: 'global' | 'project';
  /** Folder of the skill. */
  path: string;
}

/** Requests GUI → harness: method name → params and result. */
export interface RequestMap {
  initialize: { params: { protocolVersion: string; client: string }; result: InitializeResult };
  shutdown: { params: undefined; result: Record<string, never> };
  'session.start': {
    params: { cwd: string; provider?: Provider; model?: string; mode?: Mode; memory?: boolean };
    result: SessionState;
  };
  'session.resume': { params: { cwd: string; reference?: string }; result: SessionState };
  'session.list': { params: { cwd?: string }; result: { sessions: SessionSummary[] } };
  'session.history': { params: { sessionId: string }; result: { messages: HistoryMessage[] } };
  'session.purge': { params: { cwd: string }; result: { deletedCount: number } };
  'session.delete': { params: { sessionId: string }; result: { sessionId: string } };
  'session.compact': { params: undefined; result: Compaction };
  'session.export': { params: SessionExportParams; result: SessionExport };
  /** With `skill`, the text holds the arguments of the call and may be empty. */
  'turn.send': { params: { text: string; skill?: string }; result: { turnId: string } };
  'turn.cancel': { params: { turnId: string }; result: { cancelled: boolean } };
  'provider.list': { params: undefined; result: { providers: ProviderSummary[] } };
  'provider.switch': { params: { provider: Provider }; result: SessionState };
  'model.list': { params: { prefix?: string }; result: { models: ModelSummary[] } };
  'model.switch': { params: { model: string }; result: SessionState };
  'model.running': { params: { prefix?: string }; result: { models: RunningModel[] } };
  'model.stop': { params: { target: string }; result: { name: string; pid: number | null } };
  'thinking.toggle': { params: { enabled: boolean }; result: { enabled: boolean } };
  'mode.set': { params: { mode: Mode }; result: SessionState };
  'tools.list': { params: { prefix?: string }; result: { tools: ToolSummary[] } };
  'context.usage': { params: undefined; result: ContextUsage };
  /** Without `cwd` — the whole memory; with it — the global entries and those of its project. */
  'memory.list': { params: { cwd?: string }; result: { entries: MemoryEntry[] } };
  'memory.add': {
    params: { text: string; scope?: MemoryScope; cwd?: string };
    result: MemoryEntry;
  };
  'memory.update': { params: { id: string; text: string }; result: MemoryEntry };
  'memory.delete': { params: { id: string }; result: { id: string } };
  /** Switch of the open session, stored in its JSONL; refused during a turn. */
  'memory.toggle': { params: { enabled: boolean }; result: { enabled: boolean } };
  'memory.export': { params: { cwd?: string; path?: string }; result: MemoryExport };
  /** Writes `INIT.md` of the project of the current session; refused in a chat. */
  'project.init': { params: undefined; result: ProjectInitResult };
  /** Skills a folder sees; without `cwd` — the global ones only. */
  'skills.list': { params: { cwd?: string }; result: { skills: SkillSummary[] } };
  'answer.save': {
    params: { path: string; skipCurrentTurn?: boolean };
    result: { file: string; characters: number };
  };
}

export type RequestMethod = keyof RequestMap;
export type RequestParams<M extends RequestMethod> = RequestMap[M]['params'];
export type RequestResult<M extends RequestMethod> = RequestMap[M]['result'];

/** Methods owned by the main process: the renderer never sends them. */
export const LIFECYCLE_METHODS = ['initialize', 'shutdown'] as const;
export type LifecycleMethod = (typeof LIFECYCLE_METHODS)[number];
export type ClientMethod = Exclude<RequestMethod, LifecycleMethod>;

export const CLIENT_METHODS: readonly ClientMethod[] = [
  'session.start',
  'session.resume',
  'session.list',
  'session.history',
  'session.purge',
  'session.delete',
  'session.compact',
  'session.export',
  'turn.send',
  'turn.cancel',
  'provider.list',
  'provider.switch',
  'model.list',
  'model.switch',
  'model.running',
  'model.stop',
  'thinking.toggle',
  'mode.set',
  'tools.list',
  'context.usage',
  'memory.list',
  'memory.add',
  'memory.update',
  'memory.delete',
  'memory.toggle',
  'memory.export',
  'project.init',
  'skills.list',
  'answer.save',
];

export function isClientMethod(method: unknown): method is ClientMethod {
  return typeof method === 'string' && (CLIENT_METHODS as readonly string[]).includes(method);
}

export type TurnStatus = 'completed' | 'cancelled' | 'interrupted';

/** Notifications harness → GUI: method name → params. */
export interface NotificationMap {
  'turn.thinking': { turnId: string; text: string };
  'turn.content': { turnId: string; text: string };
  'turn.toolCall': { turnId: string } & ToolCall;
  'turn.toolResult': {
    turnId: string;
    callId: string;
    name: string;
    ok: boolean;
    output: string;
    truncated: boolean;
    durationMs: number;
    /** Unified diff of edit_file; output is then `Edited <path>`. */
    diff?: string;
  };
  'turn.complete': {
    turnId: string;
    status: TurnStatus;
    promptTokens: number;
    completionTokens: number;
    durationMs: number;
  };
  'turn.error': { turnId: string; code: number; message: string };
  'session.compacted': Compaction;
  /** The model saved or forgot an entry with `memory_save` / `memory_forget` during a turn. */
  'memory.changed': { entry: MemoryEntry; action: 'saved' | 'forgotten' };
  'mcp.status': {
    server: string;
    state: 'connecting' | 'connected' | 'failed';
    /** Number of tools the server exposes, once connected. */
    tools?: number;
    error?: string;
  };
  log: { level: 'info' | 'warn'; message: string };
}

export type NotificationMethod = keyof NotificationMap;

export interface Notification<M extends NotificationMethod = NotificationMethod> {
  method: M;
  params: NotificationMap[M];
}

export interface RpcErrorObject {
  code: number;
  message: string;
  data?: { harnessCode: string };
}

export const RpcErrorCode = {
  PARSE_ERROR: -32700,
  INVALID_REQUEST: -32600,
  METHOD_NOT_FOUND: -32601,
  INVALID_PARAMS: -32602,
  INTERNAL_ERROR: -32603,
  NOT_INITIALIZED: -32002,
  UNSUPPORTED_PROTOCOL: -32003,
  AGENT_LIMIT_EXCEEDED: 200001,
  TURN_IN_PROGRESS: 200002,
  MODEL_NOT_FOUND: 300001,
  THINKING_NOT_SUPPORTED: 300002,
  SESSION_NOT_FOUND: 300003,
  NOTHING_TO_SAVE: 300004,
  MODEL_NOT_LOADED: 300005,
  SESSION_IN_USE: 300006,
  MEMORY_TEXT_INVALID: 200005,
  MEMORY_REFERENCE_AMBIGUOUS: 200006,
  INIT_REQUIRES_PROJECT: 200003,
  MEMORY_REQUIRES_PROJECT: 200004,
  MEMORY_ENTRY_NOT_FOUND: 300007,
  SKILL_NOT_FOUND: 300008,
  PROVIDER_UNREACHABLE: 500001,
  LLM_RESPONSE_ERROR: 500002,
  PROVIDER_UNAVAILABLE: 500003,
  UNEXPECTED: 999999,
  /** Client-side: the harness process exited before answering. */
  PROCESS_EXITED: -32099,
} as const;

/** Error of a JSON-RPC request, raised in main and re-created in preload. */
export class HarnessRpcError extends Error {
  readonly code: number;
  readonly harnessCode: string | undefined;

  constructor(error: RpcErrorObject) {
    super(error.message);
    this.name = 'HarnessRpcError';
    this.code = error.code;
    this.harnessCode = error.data?.harnessCode;
  }
}

/** State of the harness child process as the main process sees it (not part of the wire protocol). */
export type HarnessStatus =
  | { state: 'starting' }
  | { state: 'ready'; info: InitializeResult }
  | { state: 'restarting'; attempt: number; stderr: string }
  | { state: 'failed'; reason: string; stderr: string }
  | { state: 'stopped' };
