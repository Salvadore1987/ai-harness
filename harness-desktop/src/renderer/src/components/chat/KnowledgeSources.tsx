import { FileText, MessageSquare } from 'lucide-react';
import { foundSources, sourceSession, type KnowledgeSourceHit } from '../../lib/knowledge';
import { baseName } from '../../lib/outputs';
import { panel, useWorkspace, workspace } from '../../store';

const isAbsolute = (path: string) => /^(\/|[A-Za-z]:[\\/])/.test(path);

/** Cards of the fragments a `knowledge_search` found; a click opens the file or the session. */
export function KnowledgeSources({ output }: { output: string }) {
  const hits = foundSources(output);
  if (hits.length === 0) {
    return null;
  }
  return (
    <ul aria-label="Источники" className="mb-2 flex flex-wrap gap-1.5">
      {hits.map((hit, index) => (
        <li key={index} className="max-w-full min-w-0">
          <SourceCard hit={hit} />
        </li>
      ))}
    </ul>
  );
}

function SourceCard({ hit }: { hit: KnowledgeSourceHit }) {
  const sessionsByCwd = useWorkspace((state) => state.sessionsByCwd);
  const titles = useWorkspace((state) => state.prefs.titles);
  const busy = useWorkspace((state) => state.busy);
  const session = sourceSession(hit.source, sessionsByCwd, titles);
  const file = isAbsolute(hit.source);
  const Icon = session === null ? FileText : MessageSquare;
  const open = () => {
    if (session !== null) {
      void workspace.getState().resumeSession(session.sessionId, session.cwd);
    } else {
      void panel.getState().openFile(hit.source);
    }
  };
  return (
    <button
      type="button"
      // A document of an imported bundle has no file here, a deleted session nothing to open.
      disabled={busy || (!file && session === null)}
      title={`${hit.source}\nКоллекция ${hit.collection}, сходство ${hit.score.toFixed(2)}`}
      onClick={open}
      className="flex max-w-full items-center gap-2 rounded-lg border border-border bg-raised px-2.5 py-1.5 text-left text-[12px] enabled:hover:bg-hover"
    >
      <Icon size={13} aria-hidden="true" className="flex-none text-subtle" />
      <span className="truncate text-fg-soft">{session?.title ?? baseName(hit.source)}</span>
      <span className="flex-none text-muted">
        строки {hit.startLine}–{hit.endLine} · {hit.collection}
      </span>
    </button>
  );
}
