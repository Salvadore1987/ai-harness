import { join } from 'node:path';
import { BrowserWindow, dialog, session, shell } from 'electron';
import { DEV_CSP } from '../shared/csp';

/** Opens http(s) links in the system browser; everything else is dropped. */
export function openExternally(url: string): void {
  try {
    const { protocol } = new URL(url);
    if (protocol === 'https:' || protocol === 'http:') {
      void shell.openExternal(url);
    }
  } catch {
    // Not a URL: ignore.
  }
}

/** Session-wide hardening: no permissions, relaxed CSP header only for the dev server. */
export function hardenSession(devServerUrl: string | undefined): void {
  session.defaultSession.setPermissionRequestHandler((_webContents, _permission, callback) =>
    callback(false),
  );
  if (devServerUrl !== undefined) {
    session.defaultSession.webRequest.onHeadersReceived((details, callback) => {
      callback({
        responseHeaders: { ...details.responseHeaders, 'Content-Security-Policy': [DEV_CSP] },
      });
    });
  }
}

export function createMainWindow(devServerUrl: string | undefined): BrowserWindow {
  const window = new BrowserWindow({
    width: 1400,
    height: 900,
    minWidth: 960,
    minHeight: 600,
    show: false,
    backgroundColor: '#1f1f1f',
    titleBarStyle: process.platform === 'darwin' ? 'hiddenInset' : 'default',
    // The window buttons on the middle line of the 48px headers, level with their buttons.
    trafficLightPosition: { x: 18, y: 17 },
    webPreferences: {
      preload: join(__dirname, '../preload/index.js'),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      webSecurity: true,
      spellcheck: false,
    },
  });

  window.once('ready-to-show', () => window.show());

  window.webContents.setWindowOpenHandler(({ url }) => {
    openExternally(url);
    return { action: 'deny' };
  });
  // The renderer refuses to unload while an editor holds unsaved changes.
  window.webContents.on('will-prevent-unload', (event) => {
    const choice = dialog.showMessageBoxSync(window, {
      type: 'warning',
      buttons: ['Закрыть без сохранения', 'Остаться'],
      defaultId: 1,
      cancelId: 1,
      message: 'Есть несохранённые изменения',
      detail: 'Изменения в открытом workflow или агенте будут потеряны.',
    });
    if (choice === 0) {
      event.preventDefault();
    }
  });
  window.webContents.on('will-navigate', (event, url) => {
    if (url !== window.webContents.getURL()) {
      event.preventDefault();
      openExternally(url);
    }
  });

  if (devServerUrl !== undefined) {
    void window.loadURL(devServerUrl);
  } else {
    void window.loadFile(join(__dirname, '../renderer/index.html'));
  }
  return window;
}
