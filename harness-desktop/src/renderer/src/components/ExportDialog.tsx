import type { ExportFormat } from '@shared/export';
import { exporter, useExport } from '../store';
import type { ExportOptions } from '../store/export';

const FORMATS: readonly { format: ExportFormat; label: string; hint: string }[] = [
  { format: 'markdown', label: 'Markdown', hint: '.md — текст, который можно править' },
  { format: 'pdf', label: 'PDF', hint: '.pdf — A4 для печати и отправки' },
];

const FLAGS: readonly { key: keyof Omit<ExportOptions, 'format'>; label: string }[] = [
  { key: 'thinking', label: 'Размышления' },
  { key: 'tools', label: 'Инструменты' },
  { key: 'memory', label: 'Память' },
];

/** Export of a session: format and what to include, then the save dialog of the system. */
export function ExportDialog() {
  const target = useExport((state) => state.target);
  const options = useExport((state) => state.options);
  const busy = useExport((state) => state.busy);
  const error = useExport((state) => state.error);
  const savedPath = useExport((state) => state.savedPath);
  if (target === null) {
    return null;
  }
  const actions = exporter.getState();

  return (
    <div
      className="fixed inset-0 z-50 grid place-items-center bg-black/45 p-5"
      onPointerDown={(event) => {
        if (event.target === event.currentTarget) {
          actions.close();
        }
      }}
    >
      <form
        role="dialog"
        aria-modal="true"
        aria-labelledby="export-title"
        onSubmit={(event) => {
          event.preventDefault();
          void actions.run();
        }}
        onKeyDown={(event) => {
          if (event.key === 'Escape') {
            event.preventDefault();
            actions.close();
          }
        }}
        className="flex w-full max-w-sm flex-col gap-4 rounded-[14px] border border-border-strong bg-raised p-5 shadow-2xl shadow-black/50"
      >
        <div className="flex flex-col gap-1">
          <h2 id="export-title" className="text-base font-semibold">
            Экспорт сессии
          </h2>
          <p className="truncate text-muted" title={target.title}>
            {target.title}
          </p>
        </div>

        <fieldset className="flex flex-col gap-1.5" disabled={busy}>
          <legend className="mb-1.5 text-xs text-muted">Формат</legend>
          {FORMATS.map((item) => (
            <label
              key={item.format}
              className="flex cursor-pointer items-baseline gap-2.5 rounded-lg px-2 py-1.5 hover:bg-active"
            >
              <input
                type="radio"
                name="export-format"
                value={item.format}
                checked={options.format === item.format}
                onChange={() => actions.setOptions({ format: item.format })}
                className="accent-accent"
              />
              <span className="font-medium">{item.label}</span>
              <span className="text-xs text-muted">{item.hint}</span>
            </label>
          ))}
        </fieldset>

        <fieldset className="flex flex-col gap-1.5" disabled={busy}>
          <legend className="mb-1.5 text-xs text-muted">Включить</legend>
          {FLAGS.map((item) => (
            <label
              key={item.key}
              className="flex cursor-pointer items-center gap-2.5 rounded-lg px-2 py-1 hover:bg-active"
            >
              <input
                type="checkbox"
                checked={options[item.key]}
                onChange={(event) => actions.setOptions({ [item.key]: event.target.checked })}
                className="accent-accent"
              />
              {item.label}
            </label>
          ))}
        </fieldset>

        {error !== null && (
          <p role="alert" className="text-danger">
            {error}
          </p>
        )}
        {savedPath !== null && (
          <p role="status" className="break-all text-ok">
            Сохранено: {savedPath}
          </p>
        )}

        <div className="flex justify-end gap-2">
          <button
            type="button"
            onClick={() => actions.close()}
            disabled={busy}
            className="h-9 rounded-[9px] border border-[#3a3a3a] px-3.5 hover:bg-active disabled:opacity-50"
          >
            {savedPath === null ? 'Отмена' : 'Готово'}
          </button>
          <button
            type="submit"
            autoFocus
            disabled={busy}
            className="h-9 rounded-[9px] bg-accent px-3.5 font-semibold text-surface hover:bg-[#ebb574] disabled:opacity-60"
          >
            {busy ? 'Экспорт…' : 'Экспортировать…'}
          </button>
        </div>
      </form>
    </div>
  );
}
