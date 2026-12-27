/**
 * Harness stdio JSON-RPC protocol, version 4 (docs/desktop-plan.md#протокол, ADR-007,
 * docs/assistant-context-plan.md#изменения-протокола, ADR-012, ADR-015, ADR-016).
 * Shared by main, preload and renderer. The Java side mirrors these types as records in
 * harness-infrastructure/.../in/rpc/dto.
 */

export const PROTOCOL_VERSION = '4.3';

/** Major part of a protocol version: the client and the harness must agree on it. */
export function protocolMajor(version: string): string {
  return version.split('.')[0] ?? version;
}

/** Provider id: built-in `ollama`, `anthropic` or one the user added, such as `work-deepseek`. */
export type Provider = string;
/** Protocol a provider speaks. */
export type ProviderKind = 'ollama' | 'anthropic' | 'openai-compatible' | 'claude-code';
/** `chat` — no tools; the others are the permission modes of the agent in a project (ADR-015). */
export type Mode = 'chat' | 'plan' | 'manual' | 'accept-edits' | 'auto';

/** Why a tool call needs the consent of the user. */
export type ApprovalReason =
  | 'mode'
  | 'outside_project'
  | 'permission_settings'
  | 'dangerous_command'
  | 'agent_run'
  | 'agent_create'
  | 'plan';

/** For a plan: carry it out in `manual`, carry it out in `accept-edits`, or revise it. */
export type ApprovalAnswer = 'allow' | 'always_allow' | 'reject';

/** Whose work an event or a question is. */
export interface AgentMark {
  /** Id of the `agent_run` call whose agent it is; absent for the chat or the node itself. */
  subagentId?: string;
  /** Call that started the calling agent; absent for the first level. */
  parentSubagentId?: string;
  /** Name of the agent, present with `subagentId`. */
  agent?: string;
}

/** A question of the harness: the call waits until it is answered or the turn ends. */
export interface ApprovalRequest extends AgentMark {
  turnId: string;
  approvalId: string;
  /** Tool name. */
  name: string;
  /** Arguments as JSON text, as the model sent them. */
  arguments: string;
  reason: ApprovalReason;
  /** Rule `always_allow` adds to the project settings; absent when it is not offered. */
  alwaysRule?: string;
  /** Unified diff of the change of a file; that of a new agent starts with `+++ <path>`. */
  diff?: string;
}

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
  /** The session searches the knowledge base. */
  knowledgeEnabled: boolean;
  /** Agents the model chose start without a question. */
  agentAutostart: boolean;
}

export type KnowledgeScope = 'global' | 'project';

export interface KnowledgeSource {
  /** `imported` — documents of a bundle: they exist only in the index. */
  kind: 'folder' | 'file' | 'session' | 'imported';
  /** Absolute path, session id or name in the bundle. */
  location: string;
}

/** A collection of the knowledge base (`~/.harness/knowledge`). */
export interface KnowledgeCollection {
  id: string;
  /** Slug, unique in its scope. */
  name: string;
  scope: KnowledgeScope;
  /** Project folder of a project collection; `null` for a global one. */
  project: string | null;
  sources: KnowledgeSource[];
  embeddingModel: string;
  dimensions: number;
  /** Searches use it. */
  enabled: boolean;
  documents: number;
  /** Size of the index on disk. */
  sizeBytes: number;
  indexing: boolean;
}

/** Which collection: its id, or its name as `cwd` (the current folder by default) sees it. */
export interface KnowledgeReference {
  collection: string;
  cwd?: string;
}

export interface KnowledgeIndexing {
  collection: string;
  /** New and changed documents embedded. */
  indexed: number;
  removed: number;
  unchanged: number;
  chunks: number;
  /** Stopped by `knowledge.cancel`. */
  cancelled: boolean;
}

export interface KnowledgeHit {
  collection: string;
  /** Path of the file or id of the session. */
  source: string;
  startLine: number;
  endLine: number;
  /** Heading of the Markdown section. */
  title: string | null;
  /** Cosine similarity, higher is closer. */
  score: number;
  text: string;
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
  /** Agent whose own memory it belongs to; absent for the shared one. */
  agent?: string;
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
  kind: ProviderKind;
  displayName: string;
  available: boolean;
  active: boolean;
  defaultModel: string;
}

/** A model of a provider configuration or a preset. */
export interface ProviderModel {
  name: string;
  /** Context window in tokens; `null` if unknown. */
  contextLength: number | null;
  /** The model reasons and gets a reasoning effort. */
  reasoning: boolean;
}

/** Values the user set for a stored provider; an edit form starts from these. */
export interface ProviderOverrides {
  displayName: string | null;
  baseUrl: string | null;
  defaultModel: string | null;
  models: ProviderModel[];
  /** Own values of the options of the kind; an option left out follows the preset. */
  options: Record<string, string>;
}

/** A provider configuration: never the key, only whether there is one and its end. */
export interface ProviderDefinition {
  provider: Provider;
  displayName: string;
  kind: ProviderKind;
  /** `null` for a provider of the environment. */
  preset: string | null;
  baseUrl: string;
  defaultModel: string;
  models: ProviderModel[];
  headers: Record<string, string>;
  fallbackContextLength: number | null;
  /** Values of the options of the kind in effect, by option name. */
  options: Record<string, string>;
  source: 'stored' | 'environment';
  hasKey: boolean;
  /** Last four characters of the key; empty without a key. */
  keyHint: string;
  /** `null` for a provider of the environment. */
  overrides: ProviderOverrides | null;
}

/** A preset a provider can be created from. */
export interface ProviderPreset {
  /** Also the suggested provider id. */
  id: string;
  displayName: string;
  kind: ProviderKind;
  /** `null` — the user enters it. */
  baseUrl: string | null;
  /** `null` — the user enters it. */
  defaultModel: string | null;
  keyRequired: boolean;
  keysPage: string | null;
  models: ProviderModel[];
  /** Settings only providers of this kind have, such as the sign-in mode of Claude Code. */
  options: ProviderOption[];
}

/** An allowed value of a choice option. */
export interface ProviderOptionChoice {
  value: string;
  /** A provider with this value needs an API key. */
  requiresKey: boolean;
}

/** A setting only providers of one kind have. */
export interface ProviderOption {
  /** Key in `options`. */
  name: string;
  type: 'text' | 'choice' | 'positive-integer';
  /** Allowed values of a `choice`; empty for other types. */
  choices: ProviderOptionChoice[];
  /** Value in effect when none is set; `null` if there is none. */
  defaultValue: string | null;
}

/**
 * A configuration as entered; empty values follow the preset. The only place of the protocol
 * that carries an API key: empty or absent `apiKey` keeps the stored one.
 */
export interface ProviderDraft {
  provider: Provider;
  preset: string;
  displayName?: string | null;
  baseUrl?: string | null;
  defaultModel?: string | null;
  models?: ProviderModel[];
  headers?: Record<string, string>;
  fallbackContextLength?: number | null;
  /** Values of the options of the kind; absent or `null` keeps the stored ones. */
  options?: Record<string, string> | null;
  apiKey?: string | null;
}

export interface ProviderTestResult {
  provider: Provider;
  models: string[];
  reply: string;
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
  /** For an assistant message, the answer as the user saw it, without a status marker. */
  content: string;
  toolCalls: ToolCall[];
  toolCallId: string | null;
  toolName: string | null;
  /** The tool of a tool result failed or was stopped. */
  toolError: boolean;
  /** How the turn of an assistant message ended; `null` for other roles. */
  status: TurnStatus | null;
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
  /** Work of the agents under their calls; off by default. */
  includeAgents?: boolean;
}

export interface SessionExport {
  markdown: string;
  /** File the harness wrote, `null` without `path`. */
  path: string | null;
}

/** Part of the request in `context.usage`, in the order of the system prompt. */
export type ContextSectionKind =
  'base' | 'instructions' | 'skills' | 'memory' | 'knowledge' | 'history';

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
  /** What the agent engine reported with the last turn; `null` — an estimate of the harness. */
  engine: EngineUsage | null;
}

/** Counters the agent engine of the provider (Claude Code) reported with the last turn. */
export interface EngineUsage {
  model: string;
  contextWindow: number;
  maxOutputTokens: number;
  /** Cost of the turns of the session since the start of the harness, in USD. */
  totalCostUsd: number;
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

export type AgentScope = 'global' | 'project';

/** An agent, in the shape of its Markdown file. */
export interface AgentDefinition {
  name: string;
  description: string;
  /** Empty if the file has none; the same for `model`. */
  provider: string;
  model: string;
  thinking: boolean;
  /** Skills whose text goes into the prompt. */
  skills: string[];
  systemPrompt: string;
  /** Absent — the mode of the caller. */
  permissionMode?: 'plan' | 'default' | 'acceptEdits' | 'auto';
  /** Absent — no memory of its own. */
  memory?: 'user' | 'project';
  /** Fields of the file the harness does not apply, to be sent back on save. */
  extra: Record<string, unknown>;
}

/** A broken rule of an agent, or the warning `ignored_field`. */
export interface AgentProblem {
  /** Rule in lower case, such as `unknown_skill`. */
  kind: string;
  detail?: string;
  /** Description for the user. */
  message: string;
}

export interface AgentSummary {
  name: string;
  description?: string;
  scope: AgentScope;
  /** A project agent of the same name is used instead. */
  overridden: boolean;
  /** Without warnings. */
  problems: number;
  /** Why the file cannot be read. */
  error?: string;
}

export interface Agent {
  name: string;
  scope: AgentScope;
  /** Absent if the file cannot be read. */
  definition?: AgentDefinition;
  error?: string;
  /** SHA-256 of the file, to save with. */
  revision: string;
  /** Names of the workflows that name the agent. */
  workflows: string[];
  problems: AgentProblem[];
}

export interface AgentExport {
  markdown: string;
  /** File the harness wrote, `null` without `path`. */
  path: string | null;
}

/** An agent read from a file and not stored; an empty provider or model is to be asked for. */
export interface AgentImportPreview {
  definition: AgentDefinition;
  problems: AgentProblem[];
  /** Agents that already have the name, with the revision to replace them with. */
  taken: { scope: AgentScope; revision: string }[];
}

/** Requests GUI → harness: method name → params and result. */
export type WorkflowScope = 'global' | 'project';
export type WorkflowNodeType = 'agent' | 'decision' | 'join';

/** A node of a workflow, in the shape of its YAML file. */
export interface WorkflowNode {
  type: WorkflowNodeType;
  /** Agent that does the work, instead of `provider`, `model`, `thinking` and `tools`. */
  agent?: string;
  provider?: string;
  model?: string;
  thinking?: boolean;
  tools?: string[];
  /** Template of the prompt of an agent or the question of a decision. */
  prompt?: string;
  /** Targets by outcome; several targets start parallel branches, `end` ends the run. */
  outcomes?: Record<string, string[]>;
  maxVisits?: number;
  /** Decision the run goes to instead of failing when `maxVisits` is used up. */
  onLimit?: string;
  position?: { x: number; y: number };
}

export interface WorkflowDefinition {
  name: string;
  description?: string;
  start?: string;
  /** Nodes by id, in the order of the file. */
  nodes: Record<string, WorkflowNode>;
}

/** A broken rule of a workflow, or a warning such as `no_knowledge`. */
export interface WorkflowProblem {
  /** Rule in lower case, such as `unknown_target`. */
  kind: string;
  node?: string;
  detail?: string;
  /** Description for the user, without the node. */
  message: string;
}

export interface WorkflowSummary {
  name: string;
  description?: string;
  scope: WorkflowScope;
  problems: number;
  /** Why the file cannot be read. */
  error?: string;
}

export interface Workflow {
  name: string;
  scope: WorkflowScope;
  /** Absent if the file cannot be read. */
  definition?: WorkflowDefinition;
  error?: string;
  /** SHA-256 of the file, to save with. */
  revision: string;
  problems: WorkflowProblem[];
  /** The file has YAML comments, which saving from the editor drops. */
  comments: boolean;
}

export type WorkflowRunStatus =
  'running' | 'waiting' | 'completed' | 'failed' | 'cancelled' | 'interrupted';
export type WorkflowNodeStatus = 'running' | 'waiting' | 'completed' | 'failed' | 'cancelled';

export interface WorkflowNodeState {
  status: WorkflowNodeStatus;
  visits: number;
  /** Filled prompt of a decision. */
  question?: string;
  /** Answer of the agent or comment of the user, of the last completed visit. */
  answer?: string;
  outcome?: string;
  promptTokens?: number;
  completionTokens?: number;
  durationMs?: number;
  failure?: { reason: string; message: string };
}

export interface WorkflowRunSummary {
  runId: string;
  workflowName: string;
  input: string;
  status: WorkflowRunStatus;
  result?: string;
  startedAt: string;
  finishedAt?: string;
}

export interface WorkflowRun extends WorkflowRunSummary {
  /** The workflow as it was when the run started, or as a resume with `reload` read it. */
  definition: WorkflowDefinition;
  /** Where the file of the workflow lives; absent for runs started before it was kept. */
  scope?: WorkflowScope;
  /** Revision of the file `definition` was read from; absent as `scope`. */
  revision?: string;
  /** Revisions of the copies of the agents its nodes name, by agent name. */
  agents: Record<string, string>;
  cwd: string;
  /** Nodes that work, wait for a decision or are next. */
  active: string[];
  /** States of the entered nodes, in the order of their first visit. */
  nodes: Record<string, WorkflowNodeState>;
}

export interface WorkflowToolResult {
  callId: string;
  name: string;
  ok: boolean;
  output: string;
  truncated: boolean;
  durationMs: number;
  diff?: string;
}

/** What an agent node did; texts come in fragments, `workflow.run.get` stores them whole. */
export interface WorkflowRunEvent extends AgentMark {
  runId: string;
  nodeId: string;
  visit: number;
  kind: 'thinking' | 'content' | 'toolCall' | 'toolResult' | 'failure' | 'agentWaiting';
  text?: string;
  toolCall?: ToolCall;
  toolResult?: WorkflowToolResult;
  /** Why the visit failed, for `failure`: the feed keeps every failure, the node only the last. */
  failure?: { reason: string; message: string };
  /** For `agentWaiting`: the agent that changes files now; absent when the wait is over. */
  writer?: string;
}

export interface RequestMap {
  initialize: { params: { protocolVersion: string; client: string }; result: InitializeResult };
  shutdown: { params: undefined; result: Record<string, never> };
  'session.start': {
    params: {
      cwd: string;
      provider?: Provider;
      model?: string;
      mode?: Mode;
      memory?: boolean;
      knowledge?: boolean;
      agentAutostart?: boolean;
    };
    result: SessionState;
  };
  'session.resume': { params: { cwd: string; reference?: string }; result: SessionState };
  'session.list': { params: { cwd?: string }; result: { sessions: SessionSummary[] } };
  'session.history': { params: { sessionId: string }; result: { messages: HistoryMessage[] } };
  /** What an agent did for a stored chat; `subagentId` is the id of its call. */
  'session.agentHistory': {
    params: { sessionId: string; subagentId: string };
    result: { messages: HistoryMessage[] };
  };
  'session.purge': { params: { cwd: string }; result: { deletedCount: number } };
  'session.delete': { params: { sessionId: string }; result: { sessionId: string } };
  'session.compact': { params: undefined; result: Compaction };
  'session.export': { params: SessionExportParams; result: SessionExport };
  /**
   * With `skill`, the text holds the arguments of the call and may be empty. `files` are absolute
   * paths of text files to attach; the turn does not start if one cannot be read.
   */
  'turn.send': {
    params: { text: string; skill?: string; files?: string[] };
    result: { turnId: string };
  };
  'turn.cancel': { params: { turnId: string }; result: { cancelled: boolean } };
  /** `accepted: false` — the question is no longer open. The comment is for `reject`. */
  'approval.respond': {
    params: { approvalId: string; answer: ApprovalAnswer; comment?: string };
    result: { accepted: boolean };
  };
  'provider.list': { params: undefined; result: { providers: ProviderSummary[] } };
  'provider.switch': { params: { provider: Provider }; result: SessionState };
  'provider.definitions.list': {
    params: { kind?: ProviderKind };
    result: { providers: ProviderDefinition[] };
  };
  'provider.presets.list': {
    params: { kind?: ProviderKind };
    result: { presets: ProviderPreset[] };
  };
  /** `create` refuses a taken id; `update` keeps the preset of the stored provider. */
  'provider.save': {
    params: { mode: 'create' | 'update'; draft: ProviderDraft };
    result: ProviderDefinition;
  };
  /** Removes a stored provider and its key; the provider of the session cannot be removed. */
  'provider.delete': {
    params: { provider: Provider };
    result: { provider: Provider; environmentRestored: boolean };
  };
  /** Tries a configuration, saved or not: lists the models, asks the default model. */
  'provider.test': { params: { draft: ProviderDraft }; result: ProviderTestResult };
  'model.list': {
    params: { prefix?: string; provider?: string };
    result: { models: ModelSummary[] };
  };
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
  /** Without `cwd` — every collection; with it — the global ones and those of its project. */
  'knowledge.list': { params: { cwd?: string }; result: { collections: KnowledgeCollection[] } };
  /** An empty collection; `knowledge.index` fills it. */
  'knowledge.create': {
    params: { name: string; scope?: KnowledgeScope; sources?: string[]; cwd?: string };
    result: KnowledgeCollection;
  };
  'knowledge.update': {
    params: KnowledgeReference & {
      addSources?: string[];
      /** Locations as listed. */
      removeSources?: string[];
      enabled?: boolean;
    };
    result: KnowledgeCollection;
  };
  'knowledge.delete': { params: KnowledgeReference; result: KnowledgeCollection };
  /** Answers when the indexing is done; `knowledge.progress` comes meanwhile. */
  'knowledge.index': { params: KnowledgeReference; result: KnowledgeIndexing };
  'knowledge.cancel': { params: KnowledgeReference; result: { cancelled: boolean } };
  'knowledge.search': {
    params: { query: string; collection?: string; limit?: number; cwd?: string };
    result: { hits: KnowledgeHit[] };
  };
  /** The file contains the text of the documents: warn the user first. */
  'knowledge.export': {
    params: KnowledgeReference & { path?: string; format?: 'bundle' | 'jsonl'; vectors?: boolean };
    result: { collection: string; file: string; chunks: number; vectors: boolean };
  };
  /** Answers when done; text without vectors of the active model is embedded again. */
  'knowledge.import': {
    params: { path: string; cwd?: string };
    result: { collection: string; documents: number; chunks: number; reembedded: boolean };
  };
  /** Switch of the open session, stored in its JSONL; refused during a turn. */
  'knowledge.toggle': { params: { enabled: boolean }; result: { enabled: boolean } };
  /** Saves a session, the current one by default, to the `conversations` collection. */
  'knowledge.addSession': { params: { sessionId?: string }; result: KnowledgeIndexing };
  /** Writes `INIT.md` of the project of the current session; refused in a chat. */
  'project.init': { params: undefined; result: ProjectInitResult };
  /** Skills a folder sees; without `cwd` — the global ones only. */
  'skills.list': { params: { cwd?: string }; result: { skills: SkillSummary[] } };
  'answer.save': {
    params: { path: string; skipCurrentTurn?: boolean };
    result: { file: string; characters: number };
  };
  'agent.list': { params: { cwd: string }; result: { agents: AgentSummary[] } };
  /** Without `scope` — the agent the folder uses. */
  'agent.get': { params: { cwd: string; name: string; scope?: AgentScope }; result: Agent };
  'agent.validate': {
    params: { cwd: string; definition: AgentDefinition };
    result: { problems: AgentProblem[] };
  };
  /** `revision` is `null` for a new file; a file changed since then is refused. */
  'agent.save': {
    params: {
      cwd: string;
      scope: AgentScope;
      definition: AgentDefinition;
      revision: string | null;
    };
    result: { revision: string; problems: AgentProblem[] };
  };
  'agent.delete': {
    params: { cwd: string; name: string; scope: AgentScope };
    result: { deleted: boolean };
  };
  /** With `path` the harness writes the file and replaces an existing one. */
  'agent.export': {
    params: {
      cwd: string;
      name: string;
      scope?: AgentScope;
      path?: string;
      /** `model: inherit` for Claude Code; the model is kept in a field of its own. */
      modelInherit?: boolean;
    };
    result: AgentExport;
  };
  /** One document about all agents of the folder. */
  'agent.doc': { params: { cwd: string; path?: string }; result: AgentExport };
  'agent.import.preview': { params: { cwd: string; path: string }; result: AgentImportPreview };
  /** From 1 to 16, for the whole harness from the next turn on. */
  'agent.parallel.set': { params: { maxParallel: number }; result: { maxParallel: number } };
  /** Switch of the open session, stored in its JSONL; refused during a turn. */
  'agent.autostart.toggle': { params: { enabled: boolean }; result: { enabled: boolean } };
  'workflow.list': { params: { cwd: string }; result: { workflows: WorkflowSummary[] } };
  'workflow.get': { params: { cwd: string; name: string; scope: WorkflowScope }; result: Workflow };
  'workflow.validate': {
    /** Without `cwd` only the global agents are known. */
    params: { definition: WorkflowDefinition; cwd?: string };
    result: { problems: WorkflowProblem[] };
  };
  /** `revision` is `null` for a new file; a file changed since then is refused. */
  'workflow.save': {
    params: {
      cwd: string;
      scope: WorkflowScope;
      definition: WorkflowDefinition;
      revision: string | null;
    };
    result: { revision: string; problems: WorkflowProblem[] };
  };
  'workflow.delete': {
    params: { cwd: string; name: string; scope: WorkflowScope };
    result: { deleted: boolean };
  };
  /** Answers first; the run is then reported by `workflow.run.*` notifications. */
  'workflow.run.start': {
    params: { cwd: string; name: string; input: string };
    result: { runId: string; warnings: WorkflowProblem[] };
  };
  'workflow.run.cancel': { params: { runId: string }; result: { cancelled: boolean } };
  /** `reload` takes the workflow file as it is now instead of the copy of the run. */
  'workflow.run.resume': { params: { runId: string; reload?: boolean }; result: { runId: string } };
  'workflow.run.decide': {
    params: { runId: string; nodeId: string; outcome: string; comment?: string };
    result: { runId: string };
  };
  'workflow.run.list': { params: { cwd: string }; result: { runs: WorkflowRunSummary[] } };
  'workflow.run.get': {
    params: { runId: string };
    result: { run: WorkflowRun; events: WorkflowRunEvent[] };
  };
  'workflow.run.delete': { params: { runId: string }; result: { deleted: boolean } };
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
  'session.agentHistory',
  'session.purge',
  'session.delete',
  'session.compact',
  'session.export',
  'turn.send',
  'turn.cancel',
  'approval.respond',
  'provider.list',
  'provider.switch',
  'provider.definitions.list',
  'provider.presets.list',
  'provider.save',
  'provider.delete',
  'provider.test',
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
  'knowledge.list',
  'knowledge.create',
  'knowledge.update',
  'knowledge.delete',
  'knowledge.index',
  'knowledge.cancel',
  'knowledge.search',
  'knowledge.export',
  'knowledge.import',
  'knowledge.toggle',
  'knowledge.addSession',
  'project.init',
  'skills.list',
  'answer.save',
  'agent.list',
  'agent.get',
  'agent.validate',
  'agent.save',
  'agent.delete',
  'agent.export',
  'agent.doc',
  'agent.import.preview',
  'agent.parallel.set',
  'agent.autostart.toggle',
  'workflow.list',
  'workflow.get',
  'workflow.validate',
  'workflow.save',
  'workflow.delete',
  'workflow.run.start',
  'workflow.run.cancel',
  'workflow.run.resume',
  'workflow.run.decide',
  'workflow.run.list',
  'workflow.run.get',
  'workflow.run.delete',
];

export function isClientMethod(method: unknown): method is ClientMethod {
  return typeof method === 'string' && (CLIENT_METHODS as readonly string[]).includes(method);
}

export type TurnStatus = 'completed' | 'cancelled' | 'interrupted';

/** Notifications harness → GUI: method name → params. */
export interface NotificationMap {
  'turn.thinking': { turnId: string; text: string } & AgentMark;
  'turn.content': { turnId: string; text: string } & AgentMark;
  'turn.toolCall': { turnId: string } & ToolCall & AgentMark;
  'turn.toolResult': AgentMark & {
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
  /** An agent waits until `writer` has changed its files; without `writer` the wait is over. */
  'turn.agentWaiting': { turnId: string; subagentId: string; agent: string; writer?: string };
  'turn.complete': {
    turnId: string;
    status: TurnStatus;
    promptTokens: number;
    completionTokens: number;
    durationMs: number;
  };
  'turn.error': { turnId: string; code: number; message: string };
  'approval.requested': ApprovalRequest;
  /** An approved plan moved the open session to another mode during the turn. */
  'session.modeChanged': { mode: Mode };
  'session.compacted': Compaction;
  /** The model saved or forgot an entry with `memory_save` / `memory_forget` during a turn. */
  'memory.changed': { entry: MemoryEntry; action: 'saved' | 'forgotten' };
  /** Progress of an indexing or of an import that embeds again. */
  'knowledge.progress': { collectionId: string; collection: string; done: number; total: number };
  /** Lists of collections are out of date. */
  'knowledge.changed': { collection: string; action: 'saved' | 'deleted' | 'indexed' };
  /** A provider was saved or removed: lists of providers are out of date. */
  'provider.changed': { provider: Provider; action: 'saved' | 'deleted' };
  'mcp.status': {
    server: string;
    state: 'connecting' | 'connected' | 'failed';
    /** Number of tools the server exposes, once connected. */
    tools?: number;
    error?: string;
  };
  log: { level: 'info' | 'warn'; message: string };
  /**
   * A snapshot of a run was stored. The one that stops the run comes after the run has freed
   * the harness, so a decision, a resume or a chat turn may follow at once.
   */
  'workflow.run.changed': {
    runId: string;
    status: WorkflowRunStatus;
    /** The node whose state changed; absent if only the run did. */
    nodeId?: string;
    active: string[];
    nodes: Record<string, WorkflowNodeState>;
    result?: string;
  };
  'workflow.run.event': WorkflowRunEvent;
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
  COLLECTION_NAME_INVALID: 200010,
  KNOWLEDGE_REQUIRES_PROJECT: 200011,
  EMBEDDING_MODEL_MISMATCH: 200012,
  KNOWLEDGE_BUNDLE_INVALID: 200013,
  INDEXING_IN_PROGRESS: 200014,
  COLLECTION_NOT_FOUND: 300012,
  EMBEDDING_MODEL_NOT_FOUND: 300013,
  KNOWLEDGE_SOURCE_NOT_FOUND: 300014,
  SKILL_NOT_FOUND: 300008,
  WORKFLOW_NAME_INVALID: 200015,
  WORKFLOW_REQUIRES_PROJECT: 200016,
  WORKFLOW_CONFLICT: 200017,
  /** A run executes: another run or a chat turn must wait. */
  WORKFLOW_RUN_BUSY: 200019,
  WORKFLOW_RUN_STATE: 200020,
  WORKFLOW_NOT_RUNNABLE: 200021,
  AGENT_NAME_INVALID: 200022,
  AGENT_CONFLICT: 200023,
  AGENT_REQUIRES_PROJECT: 200024,
  AGENT_FILE_INVALID: 200027,
  AGENT_NOT_FOUND: 300017,
  WORKFLOW_NOT_FOUND: 300015,
  WORKFLOW_RUN_NOT_FOUND: 300016,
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
