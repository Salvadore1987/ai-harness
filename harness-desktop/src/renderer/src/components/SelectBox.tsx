import { ChevronDown } from 'lucide-react';
import type { SelectHTMLAttributes } from 'react';

/**
 * A native select with the app's own arrow: the system arrow is hidden (`appearance-none`), so
 * the rounded border never cuts it, and the chevron keeps clear of the text.
 */
export function SelectBox({ className = '', ...props }: SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <div className="relative grid">
      <select
        {...props}
        className={`appearance-none rounded-lg border border-border-strong bg-[#1b1b1b] pr-8 pl-2.5 outline-none focus:border-muted aria-invalid:border-danger disabled:cursor-not-allowed ${className}`}
      />
      <ChevronDown
        size={14}
        aria-hidden="true"
        className="pointer-events-none absolute top-1/2 right-2.5 -translate-y-1/2 text-muted"
      />
    </div>
  );
}
