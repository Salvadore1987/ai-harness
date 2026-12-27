import { MoreHorizontal } from 'lucide-react';
import {
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type CSSProperties,
  type KeyboardEvent,
  type ReactNode,
} from 'react';
import { createPortal } from 'react-dom';

export interface RowMenuItem {
  label: string;
  icon: ReactNode;
  danger?: boolean;
  onSelect: () => void;
}

interface RowMenuProps {
  label: string;
  items: RowMenuItem[];
  /** Keeps the trigger visible, e.g. on the active row. */
  alwaysVisible?: boolean;
}

/** Space between the menu, its button and the edges of the window, px. */
const GAP = 4;

/**
 * `…` button with a small dropdown over the window, so no scrolling list cuts it; it opens upwards
 * when there is no room below. Closes on outside click, scroll, Escape or a choice.
 */
export function RowMenu({ label, items, alwaysVisible = false }: RowMenuProps) {
  const [open, setOpen] = useState(false);
  const [place, setPlace] = useState<CSSProperties>({});
  const button = useRef<HTMLButtonElement>(null);
  const root = useRef<HTMLDivElement>(null);
  const menu = useRef<HTMLDivElement>(null);

  useLayoutEffect(() => {
    if (!open || button.current === null || menu.current === null) {
      return;
    }
    const { top, bottom, right } = button.current.getBoundingClientRect();
    const { width, height } = menu.current.getBoundingClientRect();
    const below = bottom + GAP;
    setPlace({
      left: Math.max(GAP, right - width),
      top: below + height + GAP <= window.innerHeight ? below : Math.max(GAP, top - GAP - height),
    });
  }, [open]);

  useEffect(() => {
    if (!open) {
      return;
    }
    menu.current?.querySelector<HTMLButtonElement>('[role="menuitem"]')?.focus();
    const close = (event: PointerEvent) => {
      const target = event.target as Node;
      if (!root.current?.contains(target) && !menu.current?.contains(target)) {
        setOpen(false);
      }
    };
    const leave = () => setOpen(false);
    document.addEventListener('pointerdown', close);
    window.addEventListener('scroll', leave, true);
    window.addEventListener('resize', leave);
    return () => {
      document.removeEventListener('pointerdown', close);
      window.removeEventListener('scroll', leave, true);
      window.removeEventListener('resize', leave);
    };
  }, [open]);

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key === 'Escape') {
      event.stopPropagation();
      setOpen(false);
      button.current?.focus();
      return;
    }
    if (event.key === 'Tab') {
      setOpen(false);
      return;
    }
    if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') {
      return;
    }
    event.preventDefault();
    const buttons = [
      ...(menu.current?.querySelectorAll<HTMLButtonElement>('[role="menuitem"]') ?? []),
    ];
    const index = buttons.indexOf(document.activeElement as HTMLButtonElement);
    const step = event.key === 'ArrowDown' ? 1 : -1;
    buttons[(index + step + buttons.length) % buttons.length]?.focus();
  };

  return (
    <div ref={root} className="relative flex-none" onKeyDown={onKeyDown}>
      <button
        ref={button}
        type="button"
        aria-label={label}
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={(event) => {
          event.stopPropagation();
          setOpen(!open);
        }}
        className={`grid size-7 place-items-center rounded-md text-subtle hover:bg-active hover:text-fg focus-visible:opacity-100 ${
          alwaysVisible || open ? 'opacity-100' : 'opacity-0 group-hover:opacity-100'
        }`}
      >
        <MoreHorizontal size={16} aria-hidden="true" />
      </button>
      {open &&
        createPortal(
          <div
            ref={menu}
            role="menu"
            aria-label={label}
            style={place}
            className="fixed z-40 min-w-44 rounded-lg border border-border-strong bg-raised p-1 shadow-xl shadow-black/40"
          >
            {items.map((item) => (
              <button
                key={item.label}
                type="button"
                role="menuitem"
                onClick={(event) => {
                  event.stopPropagation();
                  setOpen(false);
                  item.onSelect();
                }}
                className={`flex w-full items-center gap-2.5 rounded-md px-2.5 py-1.5 text-left text-[13px] outline-none hover:bg-active focus-visible:bg-active ${
                  item.danger === true ? 'text-danger' : 'text-fg-soft'
                }`}
              >
                {item.icon}
                {item.label}
              </button>
            ))}
          </div>,
          document.body,
        )}
    </div>
  );
}
