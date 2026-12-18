import { AlertCircle, ChevronRight, Loader2, Sparkles } from 'lucide-react';
import { useState } from 'react';
import type { ToolBlock } from '../../lib/chat';
import { skillName } from '../../lib/tools';

/**
 * Call of the `skill` tool: the model loaded the instructions of a skill. Collapsed it names the
 * skill; expanded it shows what the model read.
 */
export function SkillNotice({ block }: { block: ToolBlock }) {
  const [open, setOpen] = useState(false);
  const name = skillName(block.arguments);
  const result = block.result;
  const failed = result !== null && !result.ok;
  const title =
    result === null ? 'Загрузка skill' : failed ? 'Skill не загружен' : 'Загружен skill';
  const Icon = result === null ? Loader2 : failed ? AlertCircle : Sparkles;

  return (
    <div className="my-1.5 rounded-[10px] border border-border bg-[#1b1b1b] text-[13px]">
      <button
        type="button"
        aria-expanded={open}
        disabled={result === null}
        onClick={() => setOpen(!open)}
        className="flex w-full items-center gap-2 px-3 py-2 text-left disabled:cursor-default"
      >
        <Icon
          size={14}
          aria-hidden="true"
          className={`flex-none ${result === null ? 'animate-spin text-muted' : failed ? 'text-danger' : 'text-accent'}`}
        />
        <span className="font-medium">{title}</span>
        <span className="min-w-0 truncate font-mono text-fg-soft">{name}</span>
        {result !== null && (
          <ChevronRight
            size={14}
            aria-hidden="true"
            className={`ml-auto flex-none text-muted transition-transform ${open ? 'rotate-90' : ''}`}
          />
        )}
      </button>
      {open && result !== null && (
        <pre className="thin-scroll max-h-72 overflow-auto border-t border-border px-3 py-2 font-mono text-[12px] whitespace-pre-wrap break-words text-subtle">
          {result.output}
        </pre>
      )}
    </div>
  );
}
