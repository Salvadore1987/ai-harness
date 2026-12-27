import { ChevronLeft } from 'lucide-react';

/** The arrow in the header of a screen that was opened from a list. */
export function BackButton({ onClick }: { onClick: () => void }) {
  return (
    <button
      type="button"
      aria-label="Назад"
      title="Назад"
      onClick={onClick}
      className="-ml-2 grid size-8 flex-none place-items-center rounded-lg text-fg-soft hover:bg-active hover:text-fg"
    >
      <ChevronLeft size={18} aria-hidden="true" />
    </button>
  );
}
