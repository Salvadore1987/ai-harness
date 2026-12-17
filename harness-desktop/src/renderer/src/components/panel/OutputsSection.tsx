import { FileCheck2, FilePen, FilePlus, Save, type LucideIcon } from 'lucide-react';
import type { OutputKind, SessionOutput } from '../../lib/outputs';
import { panel } from '../../store';
import { SectionTitle } from '../RightPanel';

const KINDS: Readonly<Record<OutputKind, { label: string; icon: LucideIcon }>> = {
  created: { label: 'создан', icon: FilePlus },
  overwritten: { label: 'перезаписан', icon: FileCheck2 },
  edited: { label: 'изменён', icon: FilePen },
  answer: { label: 'ответ', icon: Save },
};

/** «Результаты»: files the agent wrote in this session; a click opens the preview. */
export function OutputsSection({ outputs }: { outputs: readonly SessionOutput[] }) {
  return (
    <section className="flex flex-col gap-1.5" aria-labelledby="panel-outputs">
      <SectionTitle id="panel-outputs">Результаты сессии</SectionTitle>
      {outputs.length === 0 ? (
        <p className="rounded-lg border border-dashed border-border-strong px-3 py-2.5 text-[13px] text-muted">
          Файлы, которые агент создаст или изменит в этой сессии, появятся здесь.
        </p>
      ) : (
        <ul className="flex flex-col gap-0.5">
          {outputs.map((output) => (
            <li key={output.path}>
              <OutputRow output={output} />
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function OutputRow({ output }: { output: SessionOutput }) {
  const { label, icon: Icon } = KINDS[output.kind];
  return (
    <button
      type="button"
      title={output.path}
      onClick={() => void panel.getState().openFile(output.path)}
      className="flex w-full items-center gap-2.5 rounded-lg px-2 py-1.5 text-left hover:bg-hover"
    >
      <Icon size={16} aria-hidden="true" className="flex-none text-subtle" />
      <span className="flex min-w-0 flex-1 flex-col">
        <span className="truncate font-mono text-[12.5px] text-fg">{output.name}</span>
        <span className="truncate text-[11.5px] text-muted">
          {label}
          {output.path !== output.name && ` · ${output.path}`}
        </span>
      </span>
      <OutputStat output={output} />
    </button>
  );
}

function OutputStat({ output }: { output: SessionOutput }) {
  if (output.added > 0 || output.removed > 0) {
    return (
      <span className="flex-none font-mono text-[11.5px]">
        <span className="text-ok">+{output.added}</span>{' '}
        <span className="text-danger">−{output.removed}</span>
      </span>
    );
  }
  if (output.lines !== null) {
    return (
      <span className="flex-none font-mono text-[11.5px] text-muted">{output.lines} стр.</span>
    );
  }
  return null;
}
