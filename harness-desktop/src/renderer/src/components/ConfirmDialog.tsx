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
        className="flex w-full max-w-sm flex-col gap-3 rounded-[14px] border border-border-strong bg-raised p-5 shadow-2xl shadow-black/50"
      >
        <h2 id="confirm-title" className="text-base font-semibold">
          {request.title}
        </h2>
        <p id="confirm-message" className="text-[#b5b5b5]">
          {request.message}
        </p>
        <div className="mt-1 flex justify-end gap-2">
          <button
            type="button"
            onClick={() => resolve(false)}
            className="h-9 rounded-[9px] border border-[#3a3a3a] px-3.5 hover:bg-active"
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
              className="h-9 rounded-[9px] border border-[#3a3a3a] px-3.5 hover:bg-active"
            >
              {request.alternative.label}
            </button>
          )}
          <button
            type="button"
            autoFocus
            onClick={() => resolve(true)}
            className={`h-9 rounded-[9px] px-3.5 font-semibold text-surface ${
              request.danger ? 'bg-danger hover:bg-[#f39d89]' : 'bg-accent hover:bg-[#ebb574]'
            }`}
          >
            {request.confirmLabel}
          </button>
        </div>
      </div>
    </div>
  );
}
