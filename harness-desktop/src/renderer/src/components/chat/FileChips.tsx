import { FileText, X } from 'lucide-react';
import { baseName } from '../../lib/outputs';

interface FileChipsProps {
  /** Paths or names; a chip shows the name, its tooltip the whole path. */
  files: readonly string[];
  /** Adds a button that takes the file away. */
  onRemove?: (file: string) => void;
}

/** Files attached to a message. */
export function FileChips({ files, onRemove }: FileChipsProps) {
  return (
    <ul aria-label="Приложенные файлы" className="flex flex-wrap gap-1.5">
      {files.map((file, index) => (
        <li
          key={index}
          title={file}
          className={`flex h-7 max-w-64 items-center gap-1.5 rounded-lg border border-border-strong bg-surface pl-2 text-xs text-fg-soft ${
            onRemove === undefined ? 'pr-2' : 'pr-0.5'
          }`}
        >
          <FileText size={13} aria-hidden="true" className="flex-none text-subtle" />
          <span className="truncate">{baseName(file)}</span>
          {onRemove !== undefined && (
            <button
              type="button"
              aria-label={`Убрать файл ${baseName(file)}`}
              title="Убрать"
              onClick={() => onRemove(file)}
              className="grid size-6 flex-none place-items-center rounded-md text-subtle hover:bg-hover hover:text-fg"
            >
              <X size={12} aria-hidden="true" />
            </button>
          )}
        </li>
      ))}
    </ul>
  );
}
