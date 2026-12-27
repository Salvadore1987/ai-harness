import { Check, ChevronDown } from 'lucide-react';
import {
  Fragment,
  useEffect,
  useId,
  useRef,
  useState,
  type KeyboardEvent,
  type ReactNode,
} from 'react';

export interface SelectorOption<T extends string> {
  value: T;
  label: string;
  /** Heading over the options that share it; they stand together. */
  group?: string;
  /** Second line, e.g. model size or why the option is off. */
  detail?: string;
  /** Tooltip, e.g. the full name behind a shortened label. */
  title?: string;
  disabled?: boolean;
}

interface SelectorProps<T extends string> {
  /** Accessible name, e.g. «Модель». */
  label: string;
  /** Text on the button. */
  display: ReactNode;
  /** Tooltip of the button; the label by default. */
  tooltip?: string;
  icon?: ReactNode;
  value: T | null;
  options: readonly SelectorOption<T>[];
  disabled?: boolean;
  /** Edge of the button the list lines up with; `end` for buttons at the right. */
  align?: 'start' | 'end';
  /** Shown instead of the list while it is empty. */
  emptyText?: string;
  onOpen?: () => void;
  onSelect: (value: T) => void;
}

/** Compact dropdown of the composer toolbar; the list opens upwards. */
export function Selector<T extends string>({
  label,
  display,
  tooltip,
  icon,
  value,
  options,
  disabled = false,
  align = 'start',
  emptyText = 'Пусто',
  onOpen,
  onSelect,
}: SelectorProps<T>) {
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const list = useRef<HTMLUListElement>(null);
  const listId = useId();

  useEffect(() => {
    if (!open) {
      return;
    }
    const onPointerDown = (event: PointerEvent) => {
      if (!root.current?.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener('pointerdown', onPointerDown);
    list.current?.focus();
    return () => document.removeEventListener('pointerdown', onPointerDown);
  }, [open]);

  const toggle = () => {
    if (open) {
      setOpen(false);
      return;
    }
    onOpen?.();
    setActive(
      Math.max(
        0,
        options.findIndex((option) => option.value === value),
      ),
    );
    setOpen(true);
  };

  const choose = (option: SelectorOption<T> | undefined) => {
    if (option === undefined || option.disabled === true) {
      return;
    }
    setOpen(false);
    button.current?.focus();
    onSelect(option.value);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLUListElement>) => {
    if (event.key === 'Escape') {
      // Handled here: Esc must not also stop the running turn.
      event.preventDefault();
      event.stopPropagation();
      setOpen(false);
      button.current?.focus();
    } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (options.length > 0) {
        const step = event.key === 'ArrowDown' ? 1 : -1;
        setActive((active + step + options.length) % options.length);
      }
    } else if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      choose(options[active]);
    }
  };

  return (
    <div ref={root} className="relative min-w-0">
      <button
        ref={button}
        type="button"
        aria-label={label}
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-controls={open ? listId : undefined}
        title={tooltip ?? label}
        disabled={disabled}
        onClick={toggle}
        className="flex h-7 max-w-full items-center gap-1.5 rounded-lg px-2 text-xs text-subtle hover:bg-hover hover:text-fg disabled:opacity-50 disabled:hover:bg-transparent disabled:hover:text-subtle"
      >
        {icon}
        <span className="truncate">{display}</span>
        <ChevronDown size={12} aria-hidden="true" className="flex-none" />
      </button>
      {open && (
        <ul
          ref={list}
          id={listId}
          role="listbox"
          aria-label={label}
          tabIndex={-1}
          aria-activedescendant={options.length > 0 ? `${listId}-${String(active)}` : undefined}
          onKeyDown={onKeyDown}
          className={`thin-scroll absolute bottom-full ${align === 'end' ? 'right-0' : 'left-0'} z-30 mb-2 max-h-72 w-max min-w-44 max-w-80 overflow-x-hidden overflow-y-auto rounded-lg border border-border-strong bg-raised p-1 shadow-xl shadow-black/40 outline-none`}
        >
          {options.length === 0 && (
            <li className="px-2.5 py-1.5 text-xs text-muted">{emptyText}</li>
          )}
          {options.map((option, index) => (
            <Fragment key={option.value}>
              {option.group !== undefined && option.group !== options[index - 1]?.group && (
                <li role="presentation" className="px-2.5 pt-2 pb-1 text-xs text-muted">
                  {option.group}
                </li>
              )}
              <li
                id={`${listId}-${String(index)}`}
                role="option"
                aria-selected={option.value === value}
                aria-disabled={option.disabled === true}
                title={option.title}
                onPointerEnter={() => setActive(index)}
                onClick={() => choose(option)}
                className={`flex cursor-default items-start gap-2 rounded-md px-2.5 py-1.5 ${
                  index === active ? 'bg-active' : ''
                } ${option.disabled === true ? 'opacity-45' : ''}`}
              >
                <span className="mt-0.5 w-3.5 flex-none">
                  {option.value === value && <Check size={13} aria-hidden="true" />}
                </span>
                <span className="min-w-0">
                  <span className="block truncate text-[13px] text-fg">{option.label}</span>
                  {option.detail !== undefined && (
                    <span className="block truncate text-xs text-muted">{option.detail}</span>
                  )}
                </span>
              </li>
            </Fragment>
          ))}
        </ul>
      )}
    </div>
  );
}
