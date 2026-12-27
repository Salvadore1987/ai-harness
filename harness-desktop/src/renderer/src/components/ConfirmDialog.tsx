import { useWorkspace, workspace } from '../store';

/** Modal confirmation for destructive actions, driven by `workspace.confirm`. */
export function ConfirmDialog() {
  const request = useWorkspace((state) => state.confirm);
  if (request === null) {
    return null;
  }
  const resolve = (confirmed: boolean) => void workspace.getState().resolveConfirm(confirmed);

  return (
    <div
      className="fixed inset-0 z-50 grid place-items-center bg-black/45 p-5"
      onPointerDown={(event) => {
        if (event.target === event.currentTarget) {
          resolve(false);
        }
      }}
    >
      <div
        role="alertdialog"
        aria-modal="true"
        aria-labelledby="confirm-title"
        aria-describedby="confirm-message"
        onKeyDown={(event) => {
          if (event.key === 'Escape') {
            event.preventDefault();
            resolve(false);
          }
        }}
        className="flex w-full max-w-sm flex-col gap-3 rounded-xl border border-border-strong bg-raised p-5 shadow-2xl shadow-black/50"
      >
        <h2 id="confirm-title" className="text-base font-semibold">
          {request.title}
        </h2>
        <p id="confirm-message" className="text-subtle">
          {request.message}
        </p>
        <div className="mt-1 flex justify-end gap-2">
          <button
            type="button"
            onClick={() => resolve(false)}
            className="h-8 rounded-lg border border-border-strong px-3.5 hover:bg-active"
          >
            Отмена
          </button>
          {request.alternative !== undefined && (
            <button
              type="button"
              onClick={() => {
                resolve(false);
                void request.alternative?.onChoose();
              }}
              className="h-8 rounded-lg border border-border-strong px-3.5 hover:bg-active"
            >
              {request.alternative.label}
            </button>
          )}
          <button
            type="button"
            autoFocus
            onClick={() => resolve(true)}
            className={`h-8 rounded-lg px-3.5 font-semibold text-surface ${
              request.danger ? 'bg-danger hover:bg-danger-hover' : 'bg-accent hover:bg-accent-hover'
            }`}
          >
            {request.confirmLabel}
          </button>
        </div>
      </div>
    </div>
  );
}
