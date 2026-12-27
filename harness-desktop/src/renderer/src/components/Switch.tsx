import type { ReactNode } from 'react';

interface SwitchProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  /** Announced name: the visible text stands beside, in the row. */
  label: string;
  disabled?: boolean | undefined;
  title?: string | undefined;
}

/** On/off switch with the `switch` role. */
export function Switch({ checked, onChange, label, disabled, title }: SwitchProps) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      disabled={disabled}
      title={title}
      onClick={() => onChange(!checked)}
      className="inline-flex h-7 w-11 flex-none items-center justify-center disabled:opacity-50"
    >
      <span
        aria-hidden="true"
        className={`relative block h-5 w-9 flex-none rounded-full transition-colors ${checked ? 'bg-accent' : 'bg-switch-off'}`}
      >
        <span
          className={`absolute top-0.5 left-0.5 block size-4 rounded-full bg-fg shadow-sm transition-transform ${checked ? 'translate-x-4' : 'translate-x-0'}`}
        />
      </span>
    </button>
  );
}

/** A yes/no setting: the text at the left, the switch at the right; a click on either flips it. */
export function SwitchRow({ hint, ...props }: SwitchProps & { hint?: ReactNode }) {
  return (
    <label className="flex min-h-8 items-center gap-4">
      <span className="min-w-0 flex-1">
        <span className="block text-fg-soft">{props.label}</span>
        {hint !== undefined && <span className="block text-xs text-muted">{hint}</span>}
      </span>
      <Switch {...props} />
    </label>
  );
}
