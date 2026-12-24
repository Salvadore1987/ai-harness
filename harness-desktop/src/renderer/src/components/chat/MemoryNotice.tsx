import { BookmarkMinus, BookmarkPlus } from 'lucide-react';
import type { MemoryBlock } from '../../lib/chat';

/** Inline plaque of a memory change the model made with `memory_save` or `memory_forget`. */
export function MemoryNotice({ block }: { block: MemoryBlock }) {
  const saved = block.action === 'saved';
  const Icon = saved ? BookmarkPlus : BookmarkMinus;
  const { agent } = block.entry;
  const scope =
    (block.entry.scope === 'project' ? 'проект' : 'общая') +
    (agent === undefined ? '' : ` · агент ${agent}`);
  return (
    <div
      role="note"
      className="my-1.5 flex items-start gap-2 rounded-[10px] border border-border bg-[#1b1b1b] px-3 py-2 text-[13px]"
    >
      <Icon
        size={14}
        aria-hidden="true"
        className={`mt-0.5 flex-none ${saved ? 'text-accent' : 'text-muted'}`}
      />
      <span className="min-w-0 flex-1">
        <span className="font-medium">{saved ? 'Запомнено' : 'Забыто'}</span>
        <span className="text-muted">
          {' '}
          · {scope} · {block.entry.shortId}
        </span>
        <span className={`block break-words ${saved ? 'text-fg-soft' : 'text-muted line-through'}`}>
          {block.entry.text}
        </span>
      </span>
    </div>
  );
}
