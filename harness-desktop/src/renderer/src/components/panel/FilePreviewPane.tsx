import { ArrowLeft, FolderOpen, Loader2 } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { PREVIEW_LIMIT, type FilePreview, type FilePreviewProblem } from '@shared/api';
import { baseName, previewFormat, type SessionOutput } from '../../lib/outputs';
import { panel } from '../../store';
import type { PreviewState } from '../../store/panel';
import { CodeBlock } from '../chat/CodeBlock';
import { DiffView } from '../chat/DiffView';
import { Markdown } from '../chat/Markdown';

/** Highlighting a larger file would stall the window: it is shown as plain text. */
const HIGHLIGHT_LIMIT = 64 * 1024;
const kilobytes = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 0 });

const PROBLEMS: Readonly<Record<FilePreviewProblem, string>> = {
  missing: 'Файл не найден: его удалили или переименовали.',
  outside: 'Файл лежит вне папки проекта, приложение его не открывает.',
  directory: 'Это папка, а не файл.',
  binary: 'Двоичный файл: превью недоступно.',
  unreadable: 'Файл не удалось прочитать.',
};

interface FilePreviewPaneProps {
  preview: PreviewState;
  /** The file's row in «Результаты»; it carries the diff and the revision. */
  output: SessionOutput | null;
}

/** Preview of one file: code, rendered markdown or the agent's diff, and «Открыть в Finder». */
export function FilePreviewPane({ preview, output }: FilePreviewPaneProps) {
  const [revealFailed, setRevealFailed] = useState(false);
  useReloadOnChange(output?.revision ?? 0);
  const diff = output?.diff ?? null;
  const view = diff === null ? 'file' : preview.view;
  const canReveal = preview.file?.ok === true;

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="flex flex-none items-center gap-1.5 border-b border-border px-2 py-2">
        <button
          type="button"
          aria-label="Назад к списку"
          title="Назад к списку"
          onClick={() => panel.getState().closePreview()}
          className="grid size-8 flex-none place-items-center rounded-lg text-muted hover:bg-active hover:text-fg"
        >
          <ArrowLeft size={16} aria-hidden="true" />
        </button>
        <span
          className="min-w-0 flex-1 truncate font-mono text-[12.5px] text-fg"
          title={preview.path}
        >
          {baseName(preview.path)}
        </span>
        <button
          type="button"
          disabled={!canReveal}
          onClick={() =>
            void panel
              .getState()
              .reveal(preview.path)
              .then((shown) => setRevealFailed(!shown))
          }
          className="flex h-8 flex-none items-center gap-1.5 rounded-lg border border-border-strong px-2.5 text-[12px] text-fg-soft hover:bg-active disabled:opacity-50 disabled:hover:bg-transparent"
        >
          <FolderOpen size={14} aria-hidden="true" />
          Открыть в Finder
        </button>
      </div>
      {revealFailed && (
        <p role="alert" className="px-3 pt-2 text-[12px] text-danger">
          Файл не найден в проекте.
        </p>
      )}
      {diff !== null && (
        <div role="tablist" aria-label="Вид" className="flex flex-none gap-1 px-3 pt-2.5">
          <ViewTab
            selected={view === 'file'}
            onSelect={() => panel.getState().setPreviewView('file')}
          >
            Файл
          </ViewTab>
          <ViewTab
            selected={view === 'diff'}
            onSelect={() => panel.getState().setPreviewView('diff')}
          >
            Изменения
          </ViewTab>
        </div>
      )}
      <div className="thin-scroll min-h-0 flex-1 overflow-auto px-3 py-2.5" role="tabpanel">
        {view === 'diff' && diff !== null ? (
          <DiffView diff={diff} />
        ) : (
          <FileBody path={preview.path} file={preview.file} loading={preview.loading} />
        )}
      </div>
    </div>
  );
}

/** The agent changed the open file again: read it anew. */
function useReloadOnChange(revision: number): void {
  const seen = useRef(revision);
  useEffect(() => {
    if (seen.current !== revision) {
      seen.current = revision;
      void panel.getState().reloadPreview();
    }
  }, [revision]);
}

function ViewTab({
  selected,
  onSelect,
  children,
}: {
  selected: boolean;
  onSelect: () => void;
  children: React.ReactNode;
}) {
  return (
    <button
      type="button"
      role="tab"
      aria-selected={selected}
      onClick={onSelect}
      className={`h-7 rounded-md px-2.5 text-[12.5px] ${
        selected ? 'bg-active text-fg' : 'text-muted hover:bg-hover hover:text-fg'
      }`}
    >
      {children}
    </button>
  );
}

function FileBody({
  path,
  file,
  loading,
}: {
  path: string;
  file: FilePreview | null;
  loading: boolean;
}) {
  if (file === null) {
    return loading ? (
      <p className="flex items-center gap-2 text-[13px] text-muted" role="status">
        <Loader2 size={14} aria-hidden="true" className="animate-spin" />
        Чтение файла…
      </p>
    ) : null;
  }
  if (!file.ok) {
    return <p className="text-[13px] text-muted">{PROBLEMS[file.problem]}</p>;
  }
  const format = previewFormat(path);
  return (
    <>
      {file.truncated && (
        <p className="mb-2 text-[12px] text-muted">
          Показано начало файла: {kilobytes.format(PREVIEW_LIMIT / 1024)} из{' '}
          {kilobytes.format(file.size / 1024)} КБ.
        </p>
      )}
      {file.content === '' ? (
        <p className="text-[13px] text-muted">Файл пуст.</p>
      ) : format.markdown ? (
        <Markdown text={file.content} live={false} />
      ) : file.content.length <= HIGHLIGHT_LIMIT ? (
        <CodeBlock code={file.content} language={format.language} live={false} />
      ) : (
        <pre className="font-mono text-[12px] leading-[1.55] whitespace-pre text-fg-soft">
          {file.content}
        </pre>
      )}
    </>
  );
}
