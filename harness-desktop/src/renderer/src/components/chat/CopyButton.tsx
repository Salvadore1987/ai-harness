import { Check, Copy } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';

interface CopyButtonProps {
  /** Copies and resolves to whether it worked. */
  onCopy: () => Promise<boolean>;
  label?: string;
  showLabel?: boolean;
  className?: string;
}

/** Copy button that shows a check mark for a moment after copying. */
export function CopyButton({
  onCopy,
  label = 'Копировать',
  showLabel = false,
  className = '',
}: CopyButtonProps) {
  const [copied, setCopied] = useState(false);
  const timer = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(timer.current), []);

  const copy = async () => {
    if (await onCopy()) {
      setCopied(true);
      window.clearTimeout(timer.current);
      timer.current = window.setTimeout(() => setCopied(false), 1500);
    }
  };

  const Icon = copied ? Check : Copy;
  return (
    <button
      type="button"
      aria-label={showLabel ? undefined : label}
      title={label}
      onClick={() => void copy()}
      className={`flex items-center gap-1.5 rounded-md text-muted hover:bg-hover hover:text-fg ${className}`}
    >
      <Icon size={14} aria-hidden="true" className={copied ? 'text-ok' : undefined} />
      {showLabel && <span>{copied ? 'Скопировано' : label}</span>}
    </button>
  );
}
