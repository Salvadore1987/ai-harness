interface SwitchProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  label: string;
  disabled?: boolean;
  title?: string;
  /** Shows the label next to the switch; otherwise it is only announced. */
  showLabel?: boolean;
}

/** On/off switch with the `switch` role. */
export function Switch({
  checked,
  onChange,
  label,
  disabled,
  title,
  showLabel = true,
}: SwitchProps) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={showLabel ? undefined : label}
      disabled={disabled}
      title={title}
      onClick={() => onChange(!checked)}
      className="group inline-flex flex-none items-center gap-2 whitespace-nowrap text-[12.5px] text-fg-soft disabled:opacity-50"
    >
      <span
        aria-hidden="true"
        className={`relative block h-[18px] w-8 flex-none rounded-full transition-colors ${checked ? 'bg-accent' : 'bg-border-strong'}`}
      >
        <span
          className={`absolute top-0.5 left-0.5 block size-3.5 rounded-full bg-fg shadow-sm transition-transform ${checked ? 'translate-x-3.5' : 'translate-x-0'}`}
        />
      </span>
      {showLabel && label}
    </button>
  );
}
