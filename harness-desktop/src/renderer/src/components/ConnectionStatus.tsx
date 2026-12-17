import { RotateCw } from 'lucide-react';
import type { HarnessStatus } from '@shared/protocol';

/** What to show instead of the chat while the harness process is not ready. */
export function ConnectionStatus({
  status,
}: {
  status: Exclude<HarnessStatus, { state: 'ready' }>;
}) {
  if (status.state !== 'failed') {
    const text =
      status.state === 'restarting'
        ? `Harness упал, перезапуск (попытка ${String(status.attempt)})…`
        : status.state === 'stopped'
          ? 'Harness остановлен'
          : 'Запуск harness…';
    return (
      <p className="text-subtle" role="status">
        {text}
      </p>
    );
  }
  return (
    <div className="flex w-full max-w-lg flex-col gap-3.5" role="alert">
      <h2 className="text-base font-semibold">Harness остановился</h2>
      <p className="text-[#b5b5b5]">{status.reason}</p>
      {status.stderr !== '' && (
        <pre className="thin-scroll max-h-64 overflow-auto rounded-[10px] border border-border bg-[#171717] p-3 font-mono text-xs leading-relaxed whitespace-pre-wrap text-[#c9c9c9]">
          {status.stderr}
        </pre>
      )}
      <button
        type="button"
        onClick={() => void window.harness.restart()}
        className="flex h-9 items-center gap-2 self-start rounded-[9px] bg-accent px-3.5 font-semibold text-surface hover:bg-[#ebb574]"
      >
        <RotateCw size={15} aria-hidden="true" />
        Перезапустить
      </button>
    </div>
  );
}
