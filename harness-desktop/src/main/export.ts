import type { PrintToPDFOptions } from 'electron';
import { withExtension, type ExportFileRequest, type ExportFormat } from '../shared/export';

/** What exporting needs from Electron and the file system; tests pass fakes. */
export interface ExportDeps {
  /** Shows the save dialog; `null` when the user cancels. */
  chooseFile(options: {
    title: string;
    defaultPath: string;
    format: ExportFormat;
  }): Promise<string | null>;
  writeFile(path: string, data: string | Uint8Array): Promise<void>;
  /** Lays the document out in a hidden window and prints it. */
  printToPdf(
    document: { title: string; markdown: string },
    options: PrintToPDFOptions,
  ): Promise<Uint8Array>;
}

const DIALOG_TITLE: Record<ExportFormat, string> = {
  markdown: 'Экспорт сессии в Markdown',
  pdf: 'Экспорт сессии в PDF',
};

/** Small grey header and footer; Chromium fills in the classes. */
const MARGIN_TEXT = 'font-family: sans-serif; font-size: 8px; color: #777; width: 100%;';

/** A4, 15 mm margins, the title on top and page numbers below. */
export const PDF_OPTIONS: PrintToPDFOptions = {
  pageSize: 'A4',
  printBackground: true,
  margins: { top: 0.6, bottom: 0.6, left: 0.6, right: 0.6 },
  displayHeaderFooter: true,
  headerTemplate: `<div style="${MARGIN_TEXT} padding: 0 15mm;"><span class="title"></span></div>`,
  footerTemplate:
    `<div style="${MARGIN_TEXT} padding: 0 15mm; text-align: right;">` +
    '<span class="pageNumber"></span> / <span class="totalPages"></span></div>',
};

/**
 * Asks where to save and writes the document in the format: Markdown as it came from the harness,
 * PDF printed from it.
 *
 * @returns the written file, or `null` when the user cancels the dialog
 */
export async function exportFile(
  deps: ExportDeps,
  format: ExportFormat,
  request: ExportFileRequest,
): Promise<string | null> {
  const chosen = await deps.chooseFile({
    title: DIALOG_TITLE[format],
    defaultPath: request.defaultPath,
    format,
  });
  if (chosen === null) {
    return null;
  }
  const path = withExtension(chosen, format);
  const data =
    format === 'markdown'
      ? request.markdown
      : await deps.printToPdf({ title: request.title, markdown: request.markdown }, PDF_OPTIONS);
  await deps.writeFile(path, data);
  return path;
}
