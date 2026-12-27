import type { ReactNode } from 'react';

/** Rows of the panel that belong together, with an explanation under them. */
export function PanelCard({ note, children }: { note?: string | undefined; children: ReactNode }) {
  return (
    <div>
      <div className="divide-y divide-border-strong overflow-hidden rounded-xl bg-card">
        {children}
      </div>
      {note !== undefined && <p className="px-3.5 pt-1.5 text-xs text-muted">{note}</p>}
    </div>
  );
}

interface PanelRowProps {
  title: string;
  detail: ReactNode;
  /** Background class of the part of the context bar this row stands for. */
  color?: string | undefined;
  /** The one action of the row: a button or a switch. */
  children: ReactNode;
}

export function PanelRow({ title, detail, color, children }: PanelRowProps) {
  return (
    <div className="flex min-h-14 items-center gap-3 py-2 pr-3 pl-3.5">
      <div className="min-w-0 flex-1">
        <div className="text-fg">{title}</div>
        <div className="flex items-center gap-1.5 text-xs text-subtle">
          {color !== undefined && (
            <span aria-hidden="true" className={`size-2 flex-none rounded-xs ${color}`} />
          )}
          <span className="min-w-0">{detail}</span>
        </div>
      </div>
      {children}
    </div>
  );
}

interface PanelButtonProps {
  children: ReactNode;
  onClick: () => void;
  title: string;
  /** Accessible name when the visible text does not say enough. */
  label?: string | undefined;
  primary?: boolean;
  disabled?: boolean;
}

export function PanelButton({
  children,
  onClick,
  title,
  label,
  primary = false,
  disabled = false,
}: PanelButtonProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      title={title}
      aria-label={label}
      className={`flex h-7 flex-none items-center gap-1.5 rounded-lg px-3 text-[13px] whitespace-nowrap disabled:opacity-50 ${
        primary
          ? 'bg-accent font-semibold text-surface enabled:hover:bg-accent-hover'
          : 'bg-border-strong text-fg enabled:hover:bg-switch-off'
      }`}
    >
      {children}
    </button>
  );
}
