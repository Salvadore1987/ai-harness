import { File, Folder, Sparkles, SquareSlash } from 'lucide-react';
import { useEffect, useRef } from 'react';

export interface Suggestion {
  id: string;
  icon: 'command' | 'skill' | 'file' | 'folder';
  label: string;
  /** Argument syntax of a command. */
  detail?: string;
  /** What it does, beside the label; may take several lines. */
  hint?: string;
  /** Small label after the description, e.g. where a skill comes from. */
  badge?: string;
}

interface SuggestionMenuProps {
  id: string;
  label: string;
  items: readonly Suggestion[];
  active: number;
  onHover: (index: number) => void;
  onPick: (index: number) => void;
}

const ICONS = { command: SquareSlash, skill: Sparkles, file: File, folder: Folder } as const;

/**
 * List over the message field for `/` commands and `@` files. Focus stays in the field: it
 * drives the list with the arrows, Enter/Tab and Esc (combobox pattern).
 */
export function SuggestionMenu({ id, label, items, active, onHover, onPick }: SuggestionMenuProps) {
  const list = useRef<HTMLUListElement>(null);

  useEffect(() => {
    list.current
      ?.querySelector(`[data-index="${String(active)}"]`)
      ?.scrollIntoView({ block: 'nearest' });
  }, [active]);

  return (
    <ul
      ref={list}
      id={id}
      role="listbox"
      aria-label={label}
      className="thin-scroll absolute inset-x-0 bottom-full z-20 mb-2 max-h-72 overflow-x-hidden overflow-y-auto rounded-xl border border-border-strong bg-raised p-1 shadow-xl shadow-black/40"
    >
      {items.map((item, index) => {
        const Icon = ICONS[item.icon];
        return (
          <li
            key={item.id}
            id={`${id}-${String(index)}`}
            data-index={index}
            role="option"
            aria-selected={index === active}
            // Keeps focus in the textarea.
            onPointerDown={(event) => event.preventDefault()}
            onPointerEnter={() => onHover(index)}
            onClick={() => onPick(index)}
            className={`flex cursor-default items-center gap-2.5 rounded-lg px-2.5 py-1.5 ${
              index === active ? 'bg-active' : ''
            }`}
          >
            <Icon size={14} aria-hidden="true" className="flex-none text-muted" />
            <span
              className={`min-w-0 font-mono text-[13px] break-words text-fg ${
                item.hint === undefined ? 'flex-1' : 'w-40 flex-none'
              }`}
            >
              {item.label}
            </span>
            {item.hint !== undefined && (
              <span className="min-w-0 flex-1 text-xs text-subtle">
                {item.hint}
                {item.detail !== undefined && item.detail !== '' && (
                  <span className="ml-2 font-mono break-words text-muted">{item.detail}</span>
                )}
              </span>
            )}
            {item.badge !== undefined && (
              <span className="flex-none rounded-md border border-border-strong px-1.5 text-xs text-muted">
                {item.badge}
              </span>
            )}
          </li>
        );
      })}
    </ul>
  );
}
