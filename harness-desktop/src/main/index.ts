import { existsSync } from 'node:fs';
import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import {
  app,
  BrowserWindow,
  clipboard,
  dialog,
  ipcMain,
  shell,
  type IpcMainInvokeEvent,
  type OpenDialogOptions,
} from 'electron';
import {
  IpcChannel,
  type BinaryInfo,
  type ClaudeLookup,
  type FileEntry,
  type FilePreview,
  type IpcResponse,
  type KnowledgePick,
  type PickedFiles,
  type ProjectFileRequest,
  type SaveFileOptions,
} from '../shared/api';
import { EXTENSIONS, isExportFileRequest, type ExportFormat } from '../shared/export';
import { applyMcpStatus, type McpServerStatus } from '../shared/mcp';
import { normalizePrefs, type Prefs } from '../shared/prefs';
import {
  HarnessRpcError,
  RpcErrorCode,
  isClientMethod,
  type HarnessStatus,
  type NotificationMap,
} from '../shared/protocol';
import { resolveBinary } from './binary';
import { locateClaude } from './claude-code';
import { chatsDirectory, ensureChatsDirectory, harnessHome } from './chats';
import { exportFile, type ExportDeps } from './export';
import { openRules, openSkills, type HarnessFileDeps } from './harness-files';
import { HarnessProcess } from './harness-process';
import { loginShellEnv } from './login-env';
import { PrefsFile } from './prefs-file';
import {
  attachable,
  knowledgeSourceOf,
  listProjectFolder,
  readProjectFile,
  relativeToProject,
  resolveProjectFile,
} from './project-files';
import { printToPdf, registerPrintIpc } from './print-window';
import { createMainWindow, hardenSession } from './window';

const devServerUrl = app.isPackaged ? undefined : process.env['ELECTRON_RENDERER_URL'];

// For the e2e tests: settings in a folder of their own, and exactly the environment the test
// passes, without what the user's login shell would add.
const userDataOverride = process.env['HARNESS_DESKTOP_USER_DATA'];
if (userDataOverride !== undefined && userDataOverride !== '') {
  app.setPath('userData', userDataOverride);
}
const skipLoginShell = process.env['HARNESS_DESKTOP_LOGIN_SHELL'] === '0';

let mainWindow: BrowserWindow | null = null;
let harness: HarnessProcess | null = null;
let quitting = false;
/** Environment of the login shell, read once at startup: the harness gets the API key from it. */
let harnessEnv: NodeJS.ProcessEnv = process.env;
/** The login shell's environment once it is read; set when the app is ready. */
let harnessEnvReady: Promise<NodeJS.ProcessEnv> = Promise.resolve(process.env);
/** Folder of the chats, created once the environment of the harness is known. */
let chatsFolder: Promise<string> | null = null;
/** MCP servers of the running process: the first states arrive before the renderer listens. */
let mcpServers: McpServerStatus[] = [];
let prefsFile: PrefsFile | null = null;

/**
 * Folder of the chats from the environment the harness runs with. A failed `mkdir` is only logged:
 * the harness then reports the missing folder when a chat starts.
 */
function chatsStore(): Promise<string> {
  chatsFolder ??= harnessEnvReady.then(async (env) => {
    const path = chatsDirectory(env, app.getPath('home'));
    try {
      return await ensureChatsDirectory(path);
    } catch (error) {
      console.warn(`[chats] cannot create ${path}: ${String(error)}`);
      return path;
    }
  });
  return chatsFolder;
}

/** Settings file in `userData`, created once the app is ready. */
function prefsStore(): PrefsFile {
  prefsFile ??= new PrefsFile(join(app.getPath('userData'), 'harness-desktop.json'));
  return prefsFile;
}

function harnessBinary(prefs: Prefs) {
  return resolveBinary({
    configured: prefs.settings.harnessBinary,
    env: harnessEnv,
    packaged: app.isPackaged,
    resourcesPath: process.resourcesPath,
    appPath: app.getAppPath(),
  });
}

/** A new binary in the settings takes effect at once: the process restarts with it. */
function applyBinary(prefs: Prefs): void {
  const { path } = harnessBinary(prefs);
  if (harness !== null && harness.command !== path) {
    harness.setCommand(path);
    void harness.restart();
  }
}

function broadcast(channel: string, payload: unknown): void {
  if (mainWindow !== null && !mainWindow.isDestroyed()) {
    mainWindow.webContents.send(channel, payload);
  }
}

function fromMainWindow(event: IpcMainInvokeEvent): boolean {
  return (
    mainWindow !== null &&
    event.sender === mainWindow.webContents &&
    event.senderFrame === mainWindow.webContents.mainFrame
  );
}

function registerIpc(): void {
  ipcMain.handle(
    IpcChannel.REQUEST,
    async (event, method: unknown, params: unknown): Promise<IpcResponse<unknown>> => {
      if (!fromMainWindow(event) || !isClientMethod(method)) {
        return {
          ok: false,
          error: { code: RpcErrorCode.METHOD_NOT_FOUND, message: 'Метод недоступен' },
        };
      }
      if (harness === null) {
        return {
          ok: false,
          error: { code: RpcErrorCode.PROCESS_EXITED, message: 'Harness не запущен' },
        };
      }
      try {
        // The method is checked against the allowlist; params are validated by the harness.
        const result: unknown = await harness.request(method, params as never);
        return { ok: true, result };
      } catch (error) {
        if (error instanceof HarnessRpcError) {
          return {
            ok: false,
            error: {
              code: error.code,
              message: error.message,
              ...(error.harnessCode === undefined
                ? {}
                : { data: { harnessCode: error.harnessCode } }),
            },
          };
        }
        return {
          ok: false,
          error: { code: RpcErrorCode.INTERNAL_ERROR, message: String(error) },
        };
      }
    },
  );
  ipcMain.handle(IpcChannel.STATUS, (event): HarnessStatus | null =>
    fromMainWindow(event) ? (harness?.status ?? { state: 'stopped' }) : null,
  );
  ipcMain.handle(
    IpcChannel.FULL_SCREEN,
    (event): boolean => fromMainWindow(event) && mainWindow?.isFullScreen() === true,
  );
  ipcMain.handle(IpcChannel.RESTART, async (event): Promise<void> => {
    if (fromMainWindow(event) && harness !== null) {
      await harness.restart();
    }
  });
  ipcMain.handle(IpcChannel.BINARY, async (event): Promise<BinaryInfo | null> => {
    if (!fromMainWindow(event)) {
      return null;
    }
    const { path, source } = harnessBinary(await prefsStore().load());
    return { path, source, exists: existsSync(path) };
  });
  ipcMain.handle(IpcChannel.MCP_SERVERS, (event): McpServerStatus[] =>
    fromMainWindow(event) ? mcpServers : [],
  );
  ipcMain.handle(IpcChannel.CHATS_DIRECTORY, (event): Promise<string | null> =>
    fromMainWindow(event) ? chatsStore() : Promise.resolve(null),
  );

  const prefs = prefsStore();
  ipcMain.handle(IpcChannel.PREFS_LOAD, (event): Promise<Prefs> =>
    fromMainWindow(event) ? prefs.load() : Promise.resolve(normalizePrefs(undefined)),
  );
  ipcMain.handle(IpcChannel.PREFS_SAVE, async (event, value: unknown): Promise<void> => {
    if (fromMainWindow(event)) {
      await prefs.save(value);
      applyBinary(normalizePrefs(value));
    }
  });
  ipcMain.handle(IpcChannel.PICK_BINARY, async (event): Promise<string | null> => {
    if (!fromMainWindow(event) || mainWindow === null) {
      return null;
    }
    const result = await dialog.showOpenDialog(mainWindow, {
      title: 'Бинарник harness',
      buttonLabel: 'Выбрать',
      properties: ['openFile', 'treatPackageAsDirectory', 'showHiddenFiles'],
    });
    return result.canceled ? null : (result.filePaths[0] ?? null);
  });
  ipcMain.handle(IpcChannel.PICK_AGENT, async (event): Promise<string | null> => {
    if (!fromMainWindow(event) || mainWindow === null) {
      return null;
    }
    const result = await dialog.showOpenDialog(mainWindow, {
      title: 'Файл агента',
      buttonLabel: 'Импортировать',
      filters: [{ name: 'Markdown', extensions: ['md'] }],
      // Agents of Claude Code live in the hidden `.claude/agents`.
      properties: ['openFile', 'showHiddenFiles'],
    });
    return result.canceled ? null : (result.filePaths[0] ?? null);
  });
  ipcMain.handle(
    IpcChannel.CLAUDE_LOCATE,
    async (event, request: unknown): Promise<ClaudeLookup> => {
      if (!fromMainWindow(event)) {
        return { found: false, error: 'Недоступно' };
      }
      const executable =
        typeof request === 'object' && request !== null
          ? (request as Record<string, unknown>)['executable']
          : null;
      return locateClaude(typeof executable === 'string' ? executable : null, {
        env: await harnessEnvReady,
        home: app.getPath('home'),
        loginShell: !skipLoginShell,
      });
    },
  );
  ipcMain.handle(IpcChannel.PICK_KNOWLEDGE, async (event, kind: unknown): Promise<string[]> => {
    const options = KNOWLEDGE_DIALOGS[kind as KnowledgePick];
    if (!fromMainWindow(event) || mainWindow === null || options === undefined) {
      return [];
    }
    const result = await dialog.showOpenDialog(mainWindow, options);
    return result.canceled ? [] : result.filePaths;
  });
  ipcMain.handle(IpcChannel.PICK_DIRECTORY, async (event): Promise<string | null> => {
    if (!fromMainWindow(event) || mainWindow === null) {
      return null;
    }
    const result = await dialog.showOpenDialog(mainWindow, {
      title: 'Папка проекта',
      buttonLabel: 'Добавить',
      properties: ['openDirectory', 'createDirectory'],
    });
    return result.canceled ? null : (result.filePaths[0] ?? null);
  });
  ipcMain.handle(IpcChannel.SAVE_FILE, async (event, options: unknown): Promise<string | null> => {
    if (!fromMainWindow(event) || mainWindow === null || !isSaveFileOptions(options)) {
      return null;
    }
    const result = await dialog.showSaveDialog(mainWindow, {
      title: options.title,
      defaultPath: options.defaultPath,
      buttonLabel: 'Сохранить',
      properties: ['createDirectory', 'showOverwriteConfirmation'],
    });
    return result.canceled ? null : result.filePath;
  });
  // Only folders of projects the user added can be listed or picked from.
  const projectRoot = async (root: unknown): Promise<string | null> =>
    typeof root === 'string' && (await prefs.load()).projects.some((item) => item.path === root)
      ? root
      : null;
  ipcMain.handle(
    IpcChannel.PICK_FILES,
    async (event, value: unknown): Promise<PickedFiles | null> => {
      if (!fromMainWindow(event) || mainWindow === null) {
        return null;
      }
      if (value === null) {
        // A chat has no project: files of any folder.
        const result = await dialog.showOpenDialog(mainWindow, {
          title: 'Приложить текстовые файлы',
          buttonLabel: 'Приложить',
          properties: ['openFile', 'multiSelections'],
        });
        return result.canceled ? null : attachable(result.filePaths);
      }
      const root = await projectRoot(value);
      if (root === null) {
        return null;
      }
      const result = await dialog.showOpenDialog(mainWindow, {
        title: 'Приложить файлы проекта',
        buttonLabel: 'Приложить',
        defaultPath: root,
        properties: ['openFile', 'multiSelections'],
      });
      return result.canceled ? null : relativeToProject(root, result.filePaths);
    },
  );
  ipcMain.handle(IpcChannel.LIST_FILES, async (event, request: unknown): Promise<FileEntry[]> => {
    if (!fromMainWindow(event) || typeof request !== 'object' || request === null) {
      return [];
    }
    const { root: value, path } = request as Record<string, unknown>;
    const root = await projectRoot(value);
    if (typeof path !== 'string' || root === null) {
      return [];
    }
    return listProjectFolder(root, path);
  });
  /** Folder or file the user indexed that holds the path: the harness keeps the list. */
  const knowledgeRoot = async (path: string): Promise<string | null> => {
    try {
      const listed = await harness?.request('knowledge.list', {});
      return listed === undefined ? null : knowledgeSourceOf(listed.collections, path);
    } catch {
      return null;
    }
  };
  const projectFile = async (
    event: IpcMainInvokeEvent,
    request: unknown,
  ): Promise<{ root: string; path: string } | null> => {
    if (!fromMainWindow(event) || typeof request !== 'object' || request === null) {
      return null;
    }
    const { root: value, path } = request as Partial<Record<keyof ProjectFileRequest, unknown>>;
    const root = await projectRoot(value);
    if (typeof path !== 'string') {
      return null;
    }
    if (root !== null) {
      const resolved = await resolveProjectFile(root, path);
      if (!('problem' in resolved) || resolved.problem !== 'outside') {
        return { root, path };
      }
    }
    const source = await knowledgeRoot(path);
    return source === null ? null : { root: source, path };
  };
  ipcMain.handle(IpcChannel.READ_FILE, async (event, request: unknown): Promise<FilePreview> => {
    const target = await projectFile(event, request);
    return target === null
      ? { ok: false, problem: 'outside' }
      : readProjectFile(target.root, target.path);
  });
  ipcMain.handle(IpcChannel.REVEAL_FILE, async (event, request: unknown): Promise<boolean> => {
    const target = await projectFile(event, request);
    if (target === null) {
      return false;
    }
    const resolved = await resolveProjectFile(target.root, target.path);
    if ('problem' in resolved) {
      return false;
    }
    shell.showItemInFolder(resolved.file);
    return true;
  });
  const exportDeps: ExportDeps = {
    chooseFile: async ({ title, defaultPath, format }) => {
      if (mainWindow === null) {
        return null;
      }
      const result = await dialog.showSaveDialog(mainWindow, {
        title,
        defaultPath,
        buttonLabel: 'Экспортировать',
        filters: [{ name: FILTER_NAME[format], extensions: [EXTENSIONS[format]] }],
        properties: ['createDirectory', 'showOverwriteConfirmation'],
      });
      return result.canceled ? null : result.filePath;
    },
    writeFile: (path, data) => writeFile(path, data),
    printToPdf: (document, options) => printToPdf(document, options, devServerUrl),
  };
  const exportHandler =
    (format: ExportFormat) =>
    async (event: IpcMainInvokeEvent, request: unknown): Promise<string | null> =>
      fromMainWindow(event) && isExportFileRequest(request)
        ? exportFile(exportDeps, format, request)
        : null;
  ipcMain.handle(IpcChannel.EXPORT_MARKDOWN, exportHandler('markdown'));
  ipcMain.handle(IpcChannel.EXPORT_PDF, exportHandler('pdf'));
  registerPrintIpc();
  const harnessFiles: HarnessFileDeps = {
    home: async () => harnessHome(await harnessEnvReady, app.getPath('home')),
    isProject: async (path) => (await projectRoot(path)) !== null,
    openPath: (path) => shell.openPath(path),
  };
  ipcMain.handle(IpcChannel.OPEN_RULES, (event, target: unknown): Promise<string | null> =>
    fromMainWindow(event) ? openRules(harnessFiles, target) : Promise.resolve(null),
  );
  ipcMain.handle(IpcChannel.OPEN_SKILLS, (event, target: unknown): Promise<string | null> =>
    fromMainWindow(event) ? openSkills(harnessFiles, target) : Promise.resolve(null),
  );
  ipcMain.handle(IpcChannel.CLIPBOARD_WRITE, async (event, text: unknown): Promise<void> => {
    if (fromMainWindow(event) && typeof text === 'string') {
      await clipboard.writeText(text);
    }
  });
}

const KNOWLEDGE_DIALOGS: Partial<Record<KnowledgePick, OpenDialogOptions>> = {
  folder: {
    title: 'Папки для базы знаний',
    buttonLabel: 'Добавить',
    properties: ['openDirectory', 'multiSelections'],
  },
  file: {
    title: 'Файлы для базы знаний',
    buttonLabel: 'Добавить',
    properties: ['openFile', 'multiSelections'],
  },
  bundle: {
    title: 'Архив базы знаний',
    buttonLabel: 'Загрузить',
    filters: [{ name: 'Архив базы знаний', extensions: ['zip'] }],
    properties: ['openFile'],
  },
};

const FILTER_NAME: Record<ExportFormat, string> = { markdown: 'Markdown', pdf: 'PDF' };

function isSaveFileOptions(value: unknown): value is SaveFileOptions {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  const record = value as Record<string, unknown>;
  return typeof record['title'] === 'string' && typeof record['defaultPath'] === 'string';
}

function openWindow(): void {
  const window = createMainWindow(devServerUrl);
  window.on('closed', () => {
    if (mainWindow === window) {
      mainWindow = null;
    }
  });
  mainWindow = window;
}

async function startHarness(): Promise<void> {
  harnessEnv = await harnessEnvReady;
  const { path: command } = harnessBinary(await prefsStore().load());
  harness = new HarnessProcess(
    {
      command,
      env: harnessEnv,
      cwd: app.getPath('home'),
      clientName: `harness-desktop ${app.getVersion()}`,
    },
    {
      onNotification: (notification) => {
        if (notification.method === 'mcp.status') {
          mcpServers = applyMcpStatus(
            mcpServers,
            notification.params as NotificationMap['mcp.status'],
          );
        }
        broadcast(IpcChannel.NOTIFICATION, notification);
      },
      onStatus: (status) => {
        // A new process connects its servers again.
        if (status.state !== 'ready') {
          mcpServers = [];
        }
        broadcast(IpcChannel.STATUS_CHANGED, status);
      },
      onDiagnostic: (message) => console.warn(`[harness] ${message}`),
    },
  );
  if (!existsSync(command)) {
    console.warn(`[harness] binary not found at ${command}`);
  }
  await harness.start();
}

app.enableSandbox();

void app.whenReady().then(() => {
  hardenSession(devServerUrl);
  harnessEnvReady = skipLoginShell ? Promise.resolve(process.env) : loginShellEnv(process.env);
  void chatsStore();
  registerIpc();
  openWindow();
  void startHarness();

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) {
      openWindow();
    }
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') {
    app.quit();
  }
});

app.on('before-quit', (event) => {
  if (quitting || harness === null) {
    return;
  }
  event.preventDefault();
  quitting = true;
  void harness.stop().finally(() => app.quit());
});
