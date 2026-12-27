import { AlertCircle, SquareSlash } from 'lucide-react';
import type { InfoEntry } from '../../lib/chat';

/** Output of a slash command in the feed, printed like the REPL does. */
export function InfoNotice({ entry }: { entry: InfoEntry }) {
  const error = entry.tone === 'error';
  const Icon = error ? AlertCircle : SquareSlash;
  return (
    <div
      role={error ? 'alert' : 'note'}
      className={`rounded-lg border px-3 py-2 text-[13px] ${
        error
          ? 'border-danger/40 bg-danger/10 text-danger'
          : 'border-border bg-sidebar text-fg-soft'
      }`}
    >
      <div className="flex items-center gap-2">
        <Icon size={14} aria-hidden="true" className={`flex-none ${error ? '' : 'text-muted'}`} />
        <span className="min-w-0">{entry.title}</span>
      </div>
      {entry.lines.length > 0 && (
        <pre className="thin-scroll mt-1.5 overflow-x-auto pl-[22px] font-mono text-xs leading-relaxed whitespace-pre text-subtle">
          {entry.lines.join('\n')}
        </pre>
      )}
    </div>
  );
}
