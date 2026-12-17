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
    purge: Call<'session.purge'>;
    delete: Call<'session.delete'>;
    compact: Call<'session.compact'>;
  };
  turn: {
    send: Call<'turn.send'>;
    cancel: Call<'turn.cancel'>;
  };
  provider: {
    list: Call<'provider.list'>;
    switch: Call<'provider.switch'>;
  };
  model: {
    list: Call<'model.list'>;
    switch: Call<'model.switch'>;
    running: Call<'model.running'>;
    stop: Call<'model.stop'>;
  };
  thinking: { toggle: Call<'thinking.toggle'> };
  mode: { set: Call<'mode.set'> };
  tools: { list: Call<'tools.list'> };
  context: { usage: Call<'context.usage'> };
  answer: { save: Call<'answer.save'> };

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
  /** Restarts the harness process (the error screen's "Перезапустить"). */
  restart(): Promise<void>;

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
     * Asks for files inside a project folder (the `+` of the composer); `null` when the user
     * cancels. `root` must be one of the projects in the settings.
     */
    pickFiles(root: string): Promise<PickedFiles | null>;
  };

  /** Files of a project, for `@` completion. */
  files: {
    /**
     * Children of a folder inside a project, folders first; `[]` when the folder is missing,
     * outside the project or `root` is not a project in the settings.
     */
    list(request: ListFilesRequest): Promise<FileEntry[]>;
  };

  /** System clipboard: the renderer has no clipboard permission of its own. */
  clipboard: {
    writeText(text: string): Promise<void>;
  };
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

export interface FileEntry {
  name: string;
  directory: boolean;
}

export interface PickedFiles {
  /** Paths relative to the project, `/`-separated. */
  files: string[];
  /** Absolute paths that cannot be mentioned: outside the project or with spaces in the name. */
  skipped: string[];
}

/** IPC channel names between preload and main. */
export const IpcChannel = {
  REQUEST: 'harness:request',
  NOTIFICATION: 'harness:notification',
  STATUS: 'harness:status',
  STATUS_CHANGED: 'harness:status-changed',
  RESTART: 'harness:restart',
  PREFS_LOAD: 'prefs:load',
  PREFS_SAVE: 'prefs:save',
  PICK_DIRECTORY: 'dialog:pick-directory',
  SAVE_FILE: 'dialog:save-file',
  PICK_FILES: 'dialog:pick-files',
  LIST_FILES: 'files:list',
  CLIPBOARD_WRITE: 'clipboard:write-text',
} as const;

/** Result of `harness:request`: errors travel as data, Electron IPC drops custom error fields. */
export type IpcResponse<T> =
  | { ok: true; result: T }
  | { ok: false; error: { code: number; message: string; data?: { harnessCode: string } } };
