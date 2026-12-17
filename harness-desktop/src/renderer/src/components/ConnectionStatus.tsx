import { RotateCw, Settings } from 'lucide-react';
import type { HarnessStatus } from '@shared/protocol';
import { chat, workspace } from '../store';
import { CopyButton } from './chat/CopyButton';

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
  const notStarted = status.reason.startsWith('Не удалось запустить');
  return (
    <div className="flex w-full max-w-lg flex-col gap-3.5" role="alert">
      <h2 className="text-base font-semibold">Harness остановился</h2>
      <p className="text-[#b5b5b5]">{status.reason}</p>
      <p className="text-[13px] text-subtle">
        {notStarted
          ? 'Проверьте путь к бинарнику в настройках: файла нет или он не запускается.'
          : 'Сессии сохранены на диске: после перезапуска открытую сессию можно продолжить.'}
      </p>
      {status.stderr !== '' && (
        <div className="overflow-hidden rounded-[10px] border border-border bg-[#171717]">
          <div className="flex h-8 items-center justify-between border-b border-border pr-1.5 pl-3 text-xs text-muted">
            <span className="font-mono">stderr</span>
            <CopyButton
              onCopy={() => chat.getState().copyText(status.stderr)}
              label="Копировать вывод"
              className="h-6 px-1.5"
            />
          </div>
          <pre className="thin-scroll max-h-64 overflow-auto p-3 font-mono text-xs leading-relaxed whitespace-pre-wrap text-[#c9c9c9]">
            {status.stderr}
          </pre>
        </div>
      )}
      <div className="flex gap-2">
        <button
          type="button"
          onClick={() => void window.harness.restart()}
          className="flex h-9 items-center gap-2 rounded-[9px] bg-accent px-3.5 font-semibold text-surface hover:bg-[#ebb574]"
        >
          <RotateCw size={15} aria-hidden="true" />
          Перезапустить
        </button>
        <button
          type="button"
          onClick={() => workspace.getState().setSettingsOpen(true)}
          className="flex h-9 items-center gap-2 rounded-[9px] border border-[#3a3a3a] px-3.5 hover:bg-active"
        >
          <Settings size={15} aria-hidden="true" />
          Настройки
        </button>
      </div>
    </div>
  );
}
