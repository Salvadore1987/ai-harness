import { contextBridge, ipcRenderer, type IpcRendererEvent } from 'electron';
import {
  IpcChannel,
  type BinaryInfo,
  type ClaudeLookup,
  type FileEntry,
  type FilePreview,
  type HarnessApi,
  type HarnessFailure,
  type IpcResponse,
  type PickedFiles,
} from '../shared/api';
import type { McpServerStatus } from '../shared/mcp';
import type { Prefs } from '../shared/prefs';
import {
  type ClientMethod,
  type HarnessStatus,
  type Notification,
  type NotificationMap,
  type NotificationMethod,
} from '../shared/protocol';

async function call(method: ClientMethod, params?: unknown): Promise<never> {
  const response = (await ipcRenderer.invoke(
    IpcChannel.REQUEST,
    method,
    params,
  )) as IpcResponse<never>;
  if (!response.ok) {
    // contextBridge keeps only `message` of an Error, so the rejection is a plain object.
    const failure: HarnessFailure = {
      code: response.error.code,
      message: response.error.message,
      harnessCode: response.error.data?.harnessCode ?? null,
    };
    // eslint-disable-next-line @typescript-eslint/only-throw-error
    throw failure;
  }
  return response.result;
}

function method(name: ClientMethod) {
  return (params?: unknown) => call(name, params);
}

const api: HarnessApi = {
  session: {
    start: method('session.start'),
    resume: method('session.resume'),
    list: method('session.list'),
    history: method('session.history'),
    agentHistory: method('session.agentHistory'),
    purge: method('session.purge'),
    delete: method('session.delete'),
    compact: method('session.compact'),
    export: method('session.export'),
  },
  turn: { send: method('turn.send'), cancel: method('turn.cancel') },
  provider: {
    list: method('provider.list'),
    switch: method('provider.switch'),
    definitions: method('provider.definitions.list'),
    presets: method('provider.presets.list'),
    save: method('provider.save'),
    delete: method('provider.delete'),
    test: method('provider.test'),
  },
  model: {
    list: method('model.list'),
    switch: method('model.switch'),
    running: method('model.running'),
    stop: method('model.stop'),
  },
  thinking: { toggle: method('thinking.toggle') },
  memory: {
    list: method('memory.list'),
    add: method('memory.add'),
    update: method('memory.update'),
    delete: method('memory.delete'),
    toggle: method('memory.toggle'),
    export: method('memory.export'),
  },
  knowledge: {
    list: method('knowledge.list'),
    create: method('knowledge.create'),
    update: method('knowledge.update'),
    delete: method('knowledge.delete'),
    index: method('knowledge.index'),
    cancel: method('knowledge.cancel'),
    search: method('knowledge.search'),
    export: method('knowledge.export'),
    import: method('knowledge.import'),
    toggle: method('knowledge.toggle'),
    addSession: method('knowledge.addSession'),
  },
  mode: { set: method('mode.set') },
  approval: { respond: method('approval.respond') },
  tools: { list: method('tools.list') },
  context: { usage: method('context.usage') },
  project: { init: method('project.init') },
  skills: { list: method('skills.list') },
  answer: { save: method('answer.save') },
  agent: {
    list: method('agent.list'),
    get: method('agent.get'),
    validate: method('agent.validate'),
    save: method('agent.save'),
    delete: method('agent.delete'),
    export: method('agent.export'),
    doc: method('agent.doc'),
    importPreview: method('agent.import.preview'),
    autostart: method('agent.autostart.toggle'),
    parallel: method('agent.parallel.set'),
  },
  workflow: {
    list: method('workflow.list'),
    get: method('workflow.get'),
    validate: method('workflow.validate'),
    save: method('workflow.save'),
    delete: method('workflow.delete'),
  },
  workflowRun: {
    start: method('workflow.run.start'),
    cancel: method('workflow.run.cancel'),
    resume: method('workflow.run.resume'),
    decide: method('workflow.run.decide'),
    list: method('workflow.run.list'),
    get: method('workflow.run.get'),
    delete: method('workflow.run.delete'),
  },

  on<M extends NotificationMethod>(name: M, callback: (params: NotificationMap[M]) => void) {
    const listener = (_event: IpcRendererEvent, notification: Notification) => {
      if (notification.method === name) {
        callback(notification.params as NotificationMap[M]);
      }
    };
    ipcRenderer.on(IpcChannel.NOTIFICATION, listener);
    return () => {
      ipcRenderer.removeListener(IpcChannel.NOTIFICATION, listener);
    };
  },

  status: () => ipcRenderer.invoke(IpcChannel.STATUS) as Promise<HarnessStatus>,

  onStatus(callback) {
    const listener = (_event: IpcRendererEvent, status: HarnessStatus) => callback(status);
    ipcRenderer.on(IpcChannel.STATUS_CHANGED, listener);
    return () => {
      ipcRenderer.removeListener(IpcChannel.STATUS_CHANGED, listener);
    };
  },

  onFullScreen(callback) {
    const listener = (_event: IpcRendererEvent, fullScreen: boolean) => callback(fullScreen);
    ipcRenderer.on(IpcChannel.FULL_SCREEN_CHANGED, listener);
    void (ipcRenderer.invoke(IpcChannel.FULL_SCREEN) as Promise<boolean>).then(callback);
    return () => {
      ipcRenderer.removeListener(IpcChannel.FULL_SCREEN_CHANGED, listener);
    };
  },

  restart: () => ipcRenderer.invoke(IpcChannel.RESTART) as Promise<void>,
  binary: () => ipcRenderer.invoke(IpcChannel.BINARY) as Promise<BinaryInfo>,
  mcpServers: () => ipcRenderer.invoke(IpcChannel.MCP_SERVERS) as Promise<McpServerStatus[]>,
  chatsDirectory: () => ipcRenderer.invoke(IpcChannel.CHATS_DIRECTORY) as Promise<string>,

  claudeCode: {
    locate: (request) =>
      ipcRenderer.invoke(IpcChannel.CLAUDE_LOCATE, request) as Promise<ClaudeLookup>,
  },

  prefs: {
    load: () => ipcRenderer.invoke(IpcChannel.PREFS_LOAD) as Promise<Prefs>,
    save: (prefs) => ipcRenderer.invoke(IpcChannel.PREFS_SAVE, prefs) as Promise<void>,
  },

  dialog: {
    pickDirectory: () => ipcRenderer.invoke(IpcChannel.PICK_DIRECTORY) as Promise<string | null>,
    saveFile: (options) =>
      ipcRenderer.invoke(IpcChannel.SAVE_FILE, options) as Promise<string | null>,
    pickFiles: (root) =>
      ipcRenderer.invoke(IpcChannel.PICK_FILES, root) as Promise<PickedFiles | null>,
    pickKnowledge: (kind) =>
      ipcRenderer.invoke(IpcChannel.PICK_KNOWLEDGE, kind) as Promise<string[]>,
    pickBinary: () => ipcRenderer.invoke(IpcChannel.PICK_BINARY) as Promise<string | null>,
    pickAgent: () => ipcRenderer.invoke(IpcChannel.PICK_AGENT) as Promise<string | null>,
  },

  files: {
    list: (request) => ipcRenderer.invoke(IpcChannel.LIST_FILES, request) as Promise<FileEntry[]>,
    read: (request) => ipcRenderer.invoke(IpcChannel.READ_FILE, request) as Promise<FilePreview>,
    reveal: (request) => ipcRenderer.invoke(IpcChannel.REVEAL_FILE, request) as Promise<boolean>,
  },

  export: {
    markdown: (request) =>
      ipcRenderer.invoke(IpcChannel.EXPORT_MARKDOWN, request) as Promise<string | null>,
    pdf: (request) => ipcRenderer.invoke(IpcChannel.EXPORT_PDF, request) as Promise<string | null>,
  },

  harnessFiles: {
    openRules: (target) =>
      ipcRenderer.invoke(IpcChannel.OPEN_RULES, target) as Promise<string | null>,
    openSkills: (target) =>
      ipcRenderer.invoke(IpcChannel.OPEN_SKILLS, target) as Promise<string | null>,
  },

  clipboard: {
    writeText: (text) => ipcRenderer.invoke(IpcChannel.CLIPBOARD_WRITE, text) as Promise<void>,
  },
};

contextBridge.exposeInMainWorld('harness', api);
