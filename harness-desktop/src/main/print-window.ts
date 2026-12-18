import { join } from 'node:path';
import { BrowserWindow, ipcMain, type PrintToPDFOptions } from 'electron';
import { PrintChannel, type PrintDocument } from '../shared/export';
import { openExternally } from './window';

/** A page that never says it is ready is given up after this long. */
const READY_TIMEOUT_MS = 30_000;

interface Pending {
  document: PrintDocument;
  ready: () => void;
}

/** Documents of the open print windows, by their `webContents` id. */
const pending = new Map<number, Pending>();

/** Answers the print pages; registered once with the other IPC handlers. */
export function registerPrintIpc(): void {
  ipcMain.handle(
    PrintChannel.DOCUMENT,
    (event): PrintDocument | null => pending.get(event.sender.id)?.document ?? null,
  );
  ipcMain.on(PrintChannel.READY, (event) => pending.get(event.sender.id)?.ready());
}

/**
 * Renders the Markdown in a hidden window (`print.html`: sandboxed, no Node, strict CSP, links
 * and navigation blocked) and prints it to PDF.
 */
export async function printToPdf(
  document: PrintDocument,
  options: PrintToPDFOptions,
  devServerUrl: string | undefined,
): Promise<Uint8Array> {
  const window = new BrowserWindow({
    show: false,
    width: 900,
    height: 1200,
    webPreferences: {
      preload: join(__dirname, '../preload/print.js'),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      webSecurity: true,
      spellcheck: false,
    },
  });
  const { webContents } = window;
  webContents.setWindowOpenHandler(({ url }) => {
    openExternally(url);
    return { action: 'deny' };
  });
  webContents.on('will-navigate', (event) => event.preventDefault());
  try {
    const ready = new Promise<void>((resolve, reject) => {
      const timer = setTimeout(
        () => reject(new Error('Страница печати не загрузилась')),
        READY_TIMEOUT_MS,
      );
      pending.set(webContents.id, {
        document,
        ready: () => {
          clearTimeout(timer);
          resolve();
        },
      });
    });
    if (devServerUrl !== undefined) {
      await window.loadURL(new URL('print.html', devServerUrl).toString());
    } else {
      await window.loadFile(join(__dirname, '../renderer/print.html'));
    }
    await ready;
    return await webContents.printToPDF(options);
  } finally {
    pending.delete(webContents.id);
    window.destroy();
  }
}
