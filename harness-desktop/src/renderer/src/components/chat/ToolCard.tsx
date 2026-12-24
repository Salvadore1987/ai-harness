import {
  Check,
  ChevronRight,
  FilePen,
  FilePlus,
  FileText,
  FolderTree,
  Globe,
  Loader2,
  PanelRightOpen,
  Plug,
  Save,
  Search,
  SquareTerminal,
  Wrench,
  X,
  type LucideIcon,
} from 'lucide-react';
import { useId, useState } from 'react';
import type { ToolBlock } from '../../lib/chat';
import { outputPath } from '../../lib/outputs';
import { panel, useWorkspace } from '../../store';
import {
  diffStats,
  formatArguments,
  formatDuration,
  mainArgument,
  toolKind,
  toolLabel,
  type ToolKind,
} from '../../lib/tools';
import { DiffView } from './DiffView';

const ICONS: Readonly<Record<ToolKind, LucideIcon>> = {
  read: FileText,
  write: FilePlus,
  edit: FilePen,
  list: FolderTree,
  search: Search,
  command: SquareTerminal,
  fetch: Globe,
  save: Save,
  mcp: Plug,
  other: Wrench,
};

/** A tool call: icon, name, main argument and status; expands to arguments, output and diff. */
export function ToolCard({ block }: { block: ToolBlock }) {
  const [open, setOpen] = useState(false);
  const bodyId = useId();
  const Icon = ICONS[toolKind(block.name)];
  const argument = mainArgument(block.arguments);
  const result = block.result;
  const stats = result?.diff != null ? diffStats(result.diff) : null;
  const cwd = useWorkspace((state) => state.session?.cwd ?? '');
  const file = outputPath(block, cwd);

  return (
    <div className="my-2 overflow-hidden rounded-[10px] border border-border bg-raised">
      <div className="flex items-center hover:bg-hover">
        <button
          type="button"
          aria-expanded={open}
          aria-controls={bodyId}
          onClick={() => setOpen(!open)}
          className="flex h-10 min-w-0 flex-1 items-center gap-2.5 px-3 text-left"
        >
          <ChevronRight
            size={14}
            aria-hidden="true"
            className={`flex-none text-muted transition-transform ${open ? 'rotate-90' : ''}`}
          />
          <Icon size={15} aria-hidden="true" className="flex-none text-subtle" />
          <span title={block.name} className="flex-none text-[13px] text-fg">
            {toolLabel(block.name)}
          </span>
          <span className="min-w-0 flex-1 truncate font-mono text-[12px] text-muted">
            {argument}
          </span>
          {stats !== null && (
            <span className="flex-none font-mono text-[11.5px]">
              <span className="text-ok">+{stats.added}</span>{' '}
              <span className="text-danger">−{stats.removed}</span>
            </span>
          )}
          {result?.durationMs != null && (
            <span className="flex-none text-[11.5px] text-muted">
              {formatDuration(result.durationMs)}
            </span>
          )}
          <ToolStatus block={block} />
        </button>
        {file !== null && (
          <button
            type="button"
            aria-label={`Открыть ${file} в панели`}
            title="Открыть в панели"
            onClick={() =>
              void panel.getState().openFile(file, result?.diff != null ? 'diff' : 'file')
            }
            className="mr-1.5 grid size-7 flex-none place-items-center rounded-md text-muted hover:bg-active hover:text-fg"
          >
            <PanelRightOpen size={14} aria-hidden="true" />
          </button>
        )}
      </div>
      {open && (
        <div id={bodyId} className="flex flex-col gap-2.5 border-t border-border px-3 py-2.5">
          <ToolDetails block={block} />
        </div>
      )}
    </div>
  );
}

export function ToolStatus({ block }: { block: ToolBlock }) {
  if (block.result === null) {
    return (
      <span className="flex-none text-accent" role="status" aria-label="Выполняется">
        <Loader2 size={14} aria-hidden="true" className="animate-spin" />
      </span>
    );
  }
  return block.result.ok ? (
    <span className="flex-none text-ok" aria-label="Готово">
      <Check size={14} aria-hidden="true" />
    </span>
  ) : (
    <span className="flex-none text-danger" aria-label="Ошибка">
      <X size={14} aria-hidden="true" />
    </span>
  );
}

function ToolDetails({ block }: { block: ToolBlock }) {
  const args = formatArguments(block.arguments);
  const result = block.result;
  return (
    <>
      {args !== '' && (
        <Section title="Аргументы">
          <Output text={args} />
        </Section>
      )}
      {result === null ? (
        <p className="text-[12.5px] text-muted">Выполняется…</p>
      ) : result.diff !== null ? (
        <Section title={result.output}>
          <DiffView diff={result.diff} />
        </Section>
      ) : (
        <Section title={result.ok ? 'Результат' : 'Ошибка'}>
          {result.output === '' ? (
            <p className="text-[12.5px] text-muted">Нет вывода</p>
          ) : (
            <Output text={result.output} />
          )}
        </Section>
      )}
      {result?.truncated === true && (
        <p className="text-[12px] text-muted">Вывод обрезан: модель получила только его начало.</p>
      )}
    </>
  );
}

export function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="flex flex-col gap-1.5">
      <h4 className="truncate text-[11.5px] font-medium text-muted">{title}</h4>
      {children}
    </section>
  );
}

export function Output({ text }: { text: string }) {
  return (
    <pre className="thin-scroll max-h-80 overflow-auto rounded-md bg-[#181818] px-3 py-2 font-mono text-[12px] leading-[1.55] whitespace-pre-wrap break-words text-fg-soft">
      {text}
    </pre>
  );
}
