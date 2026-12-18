/**
 * Export of a session to a file (docs/assistant-context-plan.md#экспорт). The harness builds the
 * Markdown (`session.export`); main asks where to save it and writes `.md` as is or prints it
 * to `.pdf` in a hidden window.
 */

export type ExportFormat = 'markdown' | 'pdf';

/** Request of `export:markdown` and `export:pdf`. */
export interface ExportFileRequest {
  /** Document from `session.export`. */
  markdown: string;
  /** Title of the session: PDF title and page header. */
  title: string;
  /** Absolute path the save dialog opens with: folder and suggested file name. */
  defaultPath: string;
}

/** What the print page renders. */
export interface PrintDocument {
  title: string;
  markdown: string;
}

/** API that the print preload exposes to the print page as `window.harnessPrint`. */
export interface PrintApi {
  /** The document to render; `null` if main has none for this window. */
  document(): Promise<PrintDocument | null>;
  /** Tells main the page is laid out and may be printed. */
  ready(): void;
}

/** IPC channels between the print page and main. */
export const PrintChannel = {
  DOCUMENT: 'print:document',
  READY: 'print:ready',
} as const;

export const EXTENSIONS: Record<ExportFormat, string> = { markdown: 'md', pdf: 'pdf' };

/** Longest file name the export suggests, without the extension. */
const NAME_LIMIT = 80;

export function isExportFileRequest(value: unknown): value is ExportFileRequest {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  const record = value as Record<string, unknown>;
  return (
    typeof record['markdown'] === 'string' &&
    typeof record['title'] === 'string' &&
    typeof record['defaultPath'] === 'string'
  );
}

/**
 * File name for a session: the title without characters that file systems refuse, then the
 * extension of the format; `session.<ext>` for an empty title.
 */
export function exportFileName(title: string, format: ExportFormat): string {
  const name = title
    // eslint-disable-next-line no-control-regex
    .replace(/[\u0000-\u001f<>:"/\\|?*]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .replace(/^\.+/, '')
    .slice(0, NAME_LIMIT)
    .trim();
  return `${name === '' ? 'session' : name}.${EXTENSIONS[format]}`;
}

/** Adds the extension of the format when the chosen file has another one. */
export function withExtension(path: string, format: ExportFormat): string {
  const extension = `.${EXTENSIONS[format]}`;
  return path.toLowerCase().endsWith(extension) ? path : `${path}${extension}`;
}
