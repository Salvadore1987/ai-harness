import { existsSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { app, BrowserWindow, clipboard, dialog, ipcMain, type IpcMainInvokeEvent } from 'electron';
import {
  IpcChannel,
  type FileEntry,
  type IpcResponse,
  type PickedFiles,
  type SaveFileOptions,
} from '../shared/api';
import { normalizePrefs, type Prefs } from '../shared/prefs';
import {
  HarnessRpcError,
  RpcErrorCode,
  isClientMethod,
  type HarnessStatus,
} from '../shared/protocol';
import { HarnessProcess } from './harness-process';
import { loginShellEnv } from './login-env';
import { PrefsFile } from './prefs-file';
import { listProjectFolder, relativeToProject } from './project-files';
import { createMainWindow, hardenSession } from './window';

const devServerUrl = app.isPackaged ? undefined : process.env['ELECTRON_RENDERER_URL'];

let mainWindow: BrowserWindow | null = null;
let harness: HarnessProcess | null = null;
let quitting = false;

/** `HARNESS_BIN`, otherwise the bundled binary, otherwise `../bin/harness` in dev. */
function harnessBinary(env: NodeJS.ProcessEnv): string {
  const configured = env['HARNESS_BIN'];
  if (configured !== undefined && configured !== '') {
    return resolve(configured);
  }
  if (app.isPackaged) {
    return join(process.resourcesPath, 'bin', 'harness');
  }
  return resolve(app.getAppPath(), '..', 'bin', 'harness');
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
  ipcMain.handle(IpcChannel.RESTART, async (event): Promise<void> => {
    if (fromMainWindow(event) && harness !== null) {
      await harness.restart();
    }
  });

  const prefs = new PrefsFile(join(app.getPath('userData'), 'harness-desktop.json'));
  ipcMain.handle(IpcChannel.PREFS_LOAD, (event): Promise<Prefs> =>
    fromMainWindow(event) ? prefs.load() : Promise.resolve(normalizePrefs(undefined)),
  );
  ipcMain.handle(IpcChannel.PREFS_SAVE, async (event, value: unknown): Promise<void> => {
    if (fromMainWindow(event)) {
      await prefs.save(value);
    }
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
      const root = fromMainWindow(event) ? await projectRoot(value) : null;
      if (root === null || mainWindow === null) {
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
  ipcMain.handle(IpcChannel.CLIPBOARD_WRITE, async (event, text: unknown): Promise<void> => {
    if (fromMainWindow(event) && typeof text === 'string') {
      await clipboard.writeText(text);
    }
  });
}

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
  const env = await loginShellEnv(process.env);
  const command = harnessBinary(env);
  harness = new HarnessProcess(
    {
      command,
      env,
      cwd: app.getPath('home'),
      clientName: `harness-desktop ${app.getVersion()}`,
    },
    {
      onNotification: (notification) => broadcast(IpcChannel.NOTIFICATION, notification),
      onStatus: (status) => broadcast(IpcChannel.STATUS_CHANGED, status),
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
