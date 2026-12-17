import { Brain, ChevronRight } from 'lucide-react';
import { useId, useState } from 'react';

interface ThinkingBlockProps {
  text: string;
  /** The turn is streaming: the block starts open. Remount (key) to apply a new default. */
  live: boolean;
  /** The model is thinking right now: this is the last block of a streaming turn. */
  active: boolean;
}

/** «Размышления»: open while the turn streams, collapsed after it. */
export function ThinkingBlock({ text, live, active }: ThinkingBlockProps) {
  const [open, setOpen] = useState(live);
  const bodyId = useId();

  return (
    <div className="my-2">
      <button
        type="button"
        aria-expanded={open}
        aria-controls={bodyId}
        onClick={() => setOpen(!open)}
        className="flex h-7 items-center gap-1.5 rounded-md pr-2 text-[13px] text-muted hover:text-fg"
      >
        <Brain size={14} aria-hidden="true" />
        <span className={active ? 'animate-pulse' : undefined}>
          {active ? 'Размышляю…' : 'Размышления'}
        </span>
        <ChevronRight
          size={13}
          aria-hidden="true"
          className={`transition-transform ${open ? 'rotate-90' : ''}`}
        />
      </button>
      {open && (
        <div
          id={bodyId}
          className="mt-1 ml-[7px] border-l border-border-strong pl-3.5 text-[13px] leading-relaxed whitespace-pre-wrap text-subtle"
        >
          {text.trim()}
        </div>
      )}
    </div>
  );
}
