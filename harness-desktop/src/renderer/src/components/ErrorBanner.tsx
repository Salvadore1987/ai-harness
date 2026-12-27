import { X } from 'lucide-react';

/** Refusal of the last action of a screen, shown until it is dismissed. */
export function ErrorBanner({ error, onDismiss }: { error: string | null; onDismiss: () => void }) {
  return (
    error !== null && (
      <div
        role="alert"
        className="mx-4 mt-3 flex items-start gap-3 rounded-lg border border-danger/40 bg-danger/10 px-3 py-2 text-[13px] text-danger"
      >
        <span className="flex-1">{error}</span>
        <button
          type="button"
          aria-label="Скрыть ошибку"
          onClick={onDismiss}
          className="text-muted hover:text-fg"
        >
          <X size={14} aria-hidden="true" />
        </button>
      </div>
    )
  );
}
