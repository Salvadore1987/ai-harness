import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import type { PrintApi } from '@shared/export';
import { PrintPage } from './PrintPage';
import './print.css';

declare global {
  interface Window {
    readonly harnessPrint: PrintApi;
  }
}

const root = document.getElementById('root');
if (root === null) {
  throw new Error('#root not found');
}
void window.harnessPrint.document().then((printed) => {
  if (printed === null) {
    window.harnessPrint.ready();
    return;
  }
  createRoot(root).render(
    <StrictMode>
      <PrintPage document={printed} />
    </StrictMode>,
  );
});
