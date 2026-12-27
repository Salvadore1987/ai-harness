import { ChevronLeft, X } from 'lucide-react';
import { workspace } from '../../store';

/** Title of the section on screen with the way back from a page inside it, and the close button. */
export function SettingsHeader({ title, onBack }: { title: string; onBack?: () => void }) {
  return (
    <div className="flex h-14 flex-none items-center gap-1 pr-4 pl-6">
      {onBack !== undefined && (
        <button
          type="button"
          aria-label="К списку"
          title="К списку"
          onClick={onBack}
          className="-ml-2 grid size-8 place-items-center rounded-lg text-fg-soft hover:bg-active hover:text-fg"
        >
          <ChevronLeft size={18} aria-hidden="true" />
        </button>
      )}
      <h3 className="min-w-0 flex-1 truncate text-base font-semibold">{title}</h3>
      <button
        type="button"
        aria-label="Закрыть настройки"
        onClick={() => workspace.getState().setSettingsOpen(false)}
        className="grid size-8 flex-none place-items-center rounded-lg text-subtle hover:bg-active hover:text-fg"
      >
        <X size={16} aria-hidden="true" />
      </button>
    </div>
  );
}

/** The scrolling part under `SettingsHeader`: the window keeps its size, the page scrolls. */
export const SETTINGS_PAGE =
  'thin-scroll min-h-0 flex-1 overflow-x-hidden overflow-y-auto px-6 pb-6';
