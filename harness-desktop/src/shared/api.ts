import type { ExportFileRequest } from './export';
import type { McpServerStatus } from './mcp';
import type { Prefs } from './prefs';
import type {
  ClientMethod,
  HarnessStatus,
  NotificationMap,
  NotificationMethod,
  RequestParams,
  RequestResult,
} from './protocol';

type Call<M extends ClientMethod> =
  RequestParams<M> extends undefined
    ? () => Promise<RequestResult<M>>
    : (params: RequestParams<M>) => Promise<RequestResult<M>>;

/**
 * Rejection of a failed request in the renderer. A plain object, not an Error: contextBridge
 * would keep only the message of an Error.
 */
export interface HarnessFailure {
  code: number;
  message: string;
  /** Six-digit harness code for harness errors, e.g. `300003`. */
  harnessCode: string | null;
}

export function isHarnessFailure(value: unknown): value is HarnessFailure {
  return (
    typeof value === 'object' &&
    value !== null &&
    typeof (value as Record<string, unknown>)['code'] === 'number' &&
    typeof (value as Record<string, unknown>)['message'] === 'string'
  );
}

/** API that preload exposes to the renderer as `window.harness`. */
export interface HarnessApi {
  session: {
    start: Call<'session.start'>;
    resume: Call<'session.resume'>;
    list: Call<'session.list'>;
    history: Call<'session.history'>;
    agentHistory: Call<'session.agentHistory'>;
    purge: Call<'session.purge'>;
    delete: Call<'session.delete'>;
    compact: Call<'session.compact'>;
    export: Call<'session.export'>;
  };
  turn: {
    send: Call<'turn.send'>;
    cancel: Call<'turn.cancel'>;
  };
  provider: {
    list: Call<'provider.list'>;
    switch: Call<'provider.switch'>;
    definitions: Call<'provider.definitions.list'>;
    presets: Call<'provider.presets.list'>;
    save: Call<'provider.save'>;
    delete: Call<'provider.delete'>;
    test: Call<'provider.test'>;
  };
  model: {
    list: Call<'model.list'>;
    switch: Call<'model.switch'>;
    running: Call<'model.running'>;
    stop: Call<'model.stop'>;
  };
  thinking: { toggle: Call<'thinking.toggle'> };
  memory: {
    list: Call<'memory.list'>;
    add: Call<'memory.add'>;
    update: Call<'memory.update'>;
    delete: Call<'memory.delete'>;
    toggle: Call<'memory.toggle'>;
    export: Call<'memory.export'>;
  };
  knowledge: {
    list: Call<'knowledge.list'>;
    create: Call<'knowledge.create'>;
    update: Call<'knowledge.update'>;
    delete: Call<'knowledge.delete'>;
    index: Call<'knowledge.index'>;
    cancel: Call<'knowledge.cancel'>;
    search: Call<'knowledge.search'>;
    export: Call<'knowledge.export'>;
    import: Call<'knowledge.import'>;
    toggle: Call<'knowledge.toggle'>;
    addSession: Call<'knowledge.addSession'>;
  };
  mode: { set: Call<'mode.set'> };
  approval: { respond: Call<'approval.respond'> };
  tools: { list: Call<'tools.list'> };
  context: { usage: Call<'context.usage'> };
  project: { init: Call<'project.init'> };
  skills: { list: Call<'skills.list'> };
  answer: { save: Call<'answer.save'> };
  agent: {
    list: Call<'agent.list'>;
    get: Call<'agent.get'>;
    validate: Call<'agent.validate'>;
    save: Call<'agent.save'>;
    delete: Call<'agent.delete'>;
    export: Call<'agent.export'>;
    doc: Call<'agent.doc'>;
    importPreview: Call<'agent.import.preview'>;
    autostart: Call<'agent.autostart.toggle'>;
    parallel: Call<'agent.parallel.set'>;
  };
  workflow: {
    list: Call<'workflow.list'>;
    get: Call<'workflow.get'>;
    validate: Call<'workflow.validate'>;
    save: Call<'workflow.save'>;
    delete: Call<'workflow.delete'>;
  };
  workflowRun: {
    start: Call<'workflow.run.start'>;
    cancel: Call<'workflow.run.cancel'>;
    resume: Call<'workflow.run.resume'>;
    decide: Call<'workflow.run.decide'>;
    list: Call<'workflow.run.list'>;
    get: Call<'workflow.run.get'>;
    delete: Call<'workflow.run.delete'>;
  };

  // Failed requests reject with a HarnessFailure.

  /** Subscribes to a harness notification; returns the unsubscribe function. */
  on<M extends NotificationMethod>(
    method: M,
    callback: (params: NotificationMap[M]) => void,
  ): () => void;

  /** Current state of the harness process. */
  status(): Promise<HarnessStatus>;
  /** Subscribes to process state changes; returns the unsubscribe function. */
  onStatus(callback: (status: HarnessStatus) => void): () => void;
  /** Tells whether the window is full screen, now and on every change; returns the unsubscribe. */
  onFullScreen(callback: (fullScreen: boolean) => void): () => void;
  /** Restarts the harness process (the error screen's "Перезапустить"). */
  restart(): Promise<void>;
  /** Which harness binary is used and whether it exists. */
  binary(): Promise<BinaryInfo>;
  /**
   * MCP servers of the running process as main has seen them so far; later changes arrive as
   * `mcp.status` notifications. Main keeps them because the first ones come before the renderer
   * may be listening.
   */
  mcpServers(): Promise<McpServerStatus[]>;
  /**
   * Absolute path of the chats folder, `<HARNESS_HOME>/chats`: the `cwd` of sessions without a
   * project. Main creates it at startup.
   */
  chatsDirectory(): Promise<string>;

  /** The installed Claude Code CLI, for the form of a Claude Code provider. */
  claudeCode: {
    /**
     * Finds `claude` as the harness would (the given path, otherwise `PATH` and the login shell)
     * and asks `claude --version`.
     */
    locate(request: ClaudeLookupRequest): Promise<ClaudeLookup>;
  };

  /** Client settings kept in `userData`: projects, pins, local titles, layout. */
  prefs: {
    load(): Promise<Prefs>;
    save(prefs: Prefs): Promise<void>;
  };

  /** System dialogs. */
  dialog: {
    /** Asks for a project folder; `null` when the user cancels. */
    pickDirectory(): Promise<string | null>;
    /** Asks where to save a file; `null` when the user cancels. */
    saveFile(options: SaveFileOptions): Promise<string | null>;
    /**
     * Asks for files to attach (the `+` of the composer); `null` when the user cancels. `root` is
     * one of the projects in the settings, or `null` in a chat, which takes text files from any
     * folder.
     */
    pickFiles(root: string | null): Promise<PickedFiles | null>;
    /**
     * Asks for folders or files to index, or for an exported bundle to import.
     *
     * @returns absolute paths; `[]` when the user cancels
     */
    pickKnowledge(kind: KnowledgePick): Promise<string[]>;
    /** Asks for the harness binary (the settings window); `null` when the user cancels. */
    pickBinary(): Promise<string | null>;
    /** Asks for the Markdown file of an agent to import; `null` when the user cancels. */
    pickAgent(): Promise<string | null>;
  };

  /** Files of a project, for `@` completion. */
  files: {
    /**
     * Children of a folder inside a project, folders first; `[]` when the folder is missing,
     * outside the project or `root` is not a project in the settings.
     */
    list(request: ListFilesRequest): Promise<FileEntry[]>;
    /**
     * Text of a file for the right panel's preview: inside a project (`path` relative to it or
     * absolute, as tools report it) or, by its absolute path, inside a source of the knowledge
     * base.
     */
    read(request: ProjectFileRequest): Promise<FilePreview>;
    /** Shows such a file in Finder; `false` when it is missing or outside both. */
    reveal(request: ProjectFileRequest): Promise<boolean>;
  };

  /**
   * Saves a document of the harness, such as that of `session.export`: main asks where and writes the file. Each resolves to
   * the written path, or `null` when the user cancels the dialog.
   */
  export: {
    markdown(request: ExportFileRequest): Promise<string | null>;
    /** Prints the Markdown to an A4 PDF in a hidden window. */
    pdf(request: ExportFileRequest): Promise<string | null>;
  };

  /**
   * Rules and skills of the harness in the system apps: main works the path out itself from
   * `HARNESS_HOME` or a project in the settings, so the renderer cannot open anything else.
   */
  harnessFiles: {
    /**
     * Opens `INIT.md` in the default editor, a missing file is not created.
     *
     * @returns the opened path, or `null` when the file is missing or the project unknown
     */
    openRules(target: HarnessFileTarget): Promise<string | null>;
    /**
     * Shows the skills folder (`skills/` of `HARNESS_HOME` or `.harness/skills` of the project)
     * in Finder, creating it when missing.
     *
     * @returns the folder, or `null` when the project is unknown or the folder cannot be made
     */
    openSkills(target: HarnessFileTarget): Promise<string | null>;
  };

  /** System clipboard: the renderer has no clipboard permission of its own. */
  clipboard: {
    writeText(text: string): Promise<void>;
  };
}

/** Whose rules or skills: the global ones, or those of a project in the settings. */
export interface HarnessFileTarget {
  /** Absolute path of the project; `null` for `HARNESS_HOME`. */
  project: string | null;
}

export interface SaveFileOptions {
  title: string;
  /** Absolute path the dialog opens with: folder and suggested file name. */
  defaultPath: string;
}

export interface ListFilesRequest {
  /** Absolute path of the project. */
  root: string;
  /** Folder relative to the project, `''` or ending with `/`. */
  path: string;
}

/** What `pickKnowledge` asks for. */
export type KnowledgePick = 'folder' | 'file' | 'bundle';

export interface ProjectFileRequest {
  /** Absolute path of the project; `null` in a chat, where only knowledge sources are open. */
  root: string | null;
  /** File relative to the project or absolute. */
  path: string;
}

/** Why a file cannot be previewed. */
export type FilePreviewProblem = 'missing' | 'outside' | 'directory' | 'binary' | 'unreadable';

export type FilePreview =
  | {
      ok: true;
      /** Absolute path after symlinks. */
      file: string;
      content: string;
      /** Size on disk in bytes. */
      size: number;
      /** Only the first `PREVIEW_LIMIT` bytes are in `content`. */
      truncated: boolean;
    }
  | { ok: false; problem: FilePreviewProblem };

/** The harness attaches files of at most this many bytes (`FileMentionExpander`). */
export const ATTACH_LIMIT = 256 * 1024;

/** The preview reads at most this many bytes of a file. */
export const PREVIEW_LIMIT = 512 * 1024;

/** Where the harness binary comes from, in order of precedence. */
export type BinarySource = 'settings' | 'env' | 'bundled' | 'dev';

export interface BinaryInfo {
  path: string;
  source: BinarySource;
  exists: boolean;
}

export interface ClaudeLookupRequest {
  /** Path from the form; `null` or empty to look `claude` up. */
  executable: string | null;
}

/** Where `claude` was found and its version, or why it was not. */
export type ClaudeLookup =
  | {
      found: true;
      path: string;
      source: 'configured' | 'path' | 'login-shell';
      /** First line of `claude --version`, such as `2.1.353 (Claude Code)`. */
      version: string;
    }
  | { found: false; error: string };

export interface FileEntry {
  name: string;
  directory: boolean;
}

export interface PickedFiles {
  /** Paths relative to the project, `/`-separated; absolute ones for a chat. */
  files: string[];
  /**
   * Absolute paths that cannot be attached. In a project: outside it or with spaces in the name;
   * in a chat: too large or not a text.
   */
  skipped: string[];
}

/** IPC channel names between preload and main. */
export const IpcChannel = {
  REQUEST: 'harness:request',
  NOTIFICATION: 'harness:notification',
  STATUS: 'harness:status',
  STATUS_CHANGED: 'harness:status-changed',
  FULL_SCREEN: 'window:full-screen',
  FULL_SCREEN_CHANGED: 'window:full-screen-changed',
  RESTART: 'harness:restart',
  BINARY: 'harness:binary',
  MCP_SERVERS: 'harness:mcp-servers',
  CHATS_DIRECTORY: 'harness:chats-directory',
  PREFS_LOAD: 'prefs:load',
  PREFS_SAVE: 'prefs:save',
  PICK_DIRECTORY: 'dialog:pick-directory',
  SAVE_FILE: 'dialog:save-file',
  PICK_FILES: 'dialog:pick-files',
  PICK_KNOWLEDGE: 'dialog:pick-knowledge',
  PICK_BINARY: 'dialog:pick-binary',
  PICK_AGENT: 'dialog:pick-agent',
  CLAUDE_LOCATE: 'claude-code:locate',
  LIST_FILES: 'files:list',
  READ_FILE: 'files:read',
  REVEAL_FILE: 'files:reveal',
  CLIPBOARD_WRITE: 'clipboard:write-text',
  EXPORT_MARKDOWN: 'export:markdown',
  EXPORT_PDF: 'export:pdf',
  OPEN_RULES: 'harness-files:open-rules',
  OPEN_SKILLS: 'harness-files:open-skills',
} as const;

/** Result of `harness:request`: errors travel as data, Electron IPC drops custom error fields. */
export type IpcResponse<T> =
  | { ok: true; result: T }
  | { ok: false; error: { code: number; message: string; data?: { harnessCode: string } } };
