import { contextBridge, ipcRenderer } from 'electron';
import { PrintChannel, type PrintApi, type PrintDocument } from '../shared/export';

const api: PrintApi = {
  document: () => ipcRenderer.invoke(PrintChannel.DOCUMENT) as Promise<PrintDocument | null>,
  ready: () => ipcRenderer.send(PrintChannel.READY),
};

contextBridge.exposeInMainWorld('harnessPrint', api);
