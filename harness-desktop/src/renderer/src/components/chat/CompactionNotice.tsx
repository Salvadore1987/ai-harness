import { Layers } from 'lucide-react';
import type { CompactionEntry } from '../../lib/chat';

const tokens = new Intl.NumberFormat('ru-RU');

/** Inline note that the history was compacted (`session.compacted`). */
export function CompactionNotice({ entry }: { entry: CompactionEntry }) {
  const { summarized, tokensBefore, tokensAfter } = entry.compaction;
  return (
    <div
      role="note"
      className="flex items-center gap-3 text-xs text-muted before:h-px before:flex-1 before:bg-border after:h-px after:flex-1 after:bg-border"
    >
      <Layers size={13} aria-hidden="true" />
      <span>
        История сжата{summarized ? ' с пересказом' : ''}: {tokens.format(tokensBefore)} →{' '}
        {tokens.format(tokensAfter)} токенов
      </span>
    </div>
  );
}
