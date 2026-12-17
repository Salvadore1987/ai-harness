import { useEffect } from 'react';
import type { HarnessStatus } from '@shared/protocol';
import { useConnection } from './store/connection';

/** Placeholder screen of the scaffold: shows the harness connection. Layout comes in step 7. */
export function App() {
  const status = useConnection((store) => store.status);
  const connect = useConnection((store) => store.connect);

  useEffect(() => connect(), [connect]);

  return (
    <main className="flex h-full items-center justify-center p-8">
      <section className="w-full max-w-lg rounded-xl border border-border bg-sidebar p-6">
        <h1 className="mb-4 text-lg font-semibold">Harness</h1>
        <StatusView status={status} />
      </section>
    </main>
  );
}

function StatusView({ status }: { status: HarnessStatus }) {
  switch (status.state) {
    case 'starting':
      return <p className="text-muted">Запуск harness…</p>;
    case 'restarting':
      return <p className="text-amber-400">Harness упал, перезапуск (попытка {status.attempt})…</p>;
    case 'stopped':
      return <p className="text-muted">Harness остановлен</p>;
    case 'failed':
      return (
        <div className="space-y-3">
          <p className="text-red-400">{status.reason}</p>
          {status.stderr !== '' && (
            <pre className="max-h-60 overflow-auto rounded bg-black/40 p-3 font-mono text-xs whitespace-pre-wrap text-muted">
              {status.stderr}
            </pre>
          )}
          <button
            type="button"
            className="rounded-md bg-neutral-700 px-3 py-1.5 text-sm hover:bg-neutral-600"
            onClick={() => void window.harness.restart()}
          >
            Перезапустить
          </button>
        </div>
      );
    case 'ready': {
      const { info } = status;
      return (
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
          <dt className="text-muted">Harness</dt>
          <dd>{info.harnessVersion}</dd>
          <dt className="text-muted">Протокол</dt>
          <dd>{info.protocolVersion}</dd>
          <dt className="text-muted">Провайдер</dt>
          <dd>
            {info.state.provider} · {info.state.model}
          </dd>
          <dt className="text-muted">Провайдеры</dt>
          <dd>
            {info.providers
              .map((p) => `${p.provider}${p.available ? '' : ' (недоступен)'}`)
              .join(', ')}
          </dd>
        </dl>
      );
    }
  }
}
