import { useConnection } from '../store/connection';
import { useWorkspace } from '../store';
import { shortModelName } from '../lib/models';

/** Active provider, its model and whether it is reachable; the harness state when not ready. */
export function ProviderStatus() {
  const status = useConnection((state) => state.status);
  const providers = useWorkspace((state) => state.providers);
  const session = useWorkspace((state) => state.session);

  if (status.state !== 'ready') {
    const text =
      status.state === 'failed'
        ? 'harness остановлен'
        : status.state === 'restarting'
          ? 'перезапуск…'
          : 'запуск…';
    return (
      <Indicator
        dot={status.state === 'failed' ? 'bg-danger' : 'bg-accent'}
        title="Harness"
        subtitle={text}
      />
    );
  }

  const active = providers.find((provider) => provider.active);
  const name = session?.provider ?? active?.provider ?? status.info.state.provider;
  const summary = providers.find((provider) => provider.provider === name);
  const model = session?.model ?? summary?.defaultModel ?? status.info.state.model;
  const available = summary?.available ?? false;
  return (
    <Indicator
      dot={available ? 'bg-ok' : 'bg-danger'}
      title={summary?.displayName ?? name}
      subtitle={`${shortModelName(model)} · ${available ? 'доступен' : 'недоступен'}`}
      tooltip={model}
    />
  );
}

interface IndicatorProps {
  dot: string;
  title: string;
  subtitle: string;
  /** Tooltip of the subtitle; the subtitle itself by default. */
  tooltip?: string;
}

function Indicator({ dot, title, subtitle, tooltip }: IndicatorProps) {
  return (
    <div className="flex min-w-0 flex-1 items-center gap-2.5" role="status">
      <span className={`size-2 flex-none rounded-full ${dot}`} aria-hidden="true" />
      <div className="flex min-w-0 flex-col leading-tight">
        <span className="text-[13px]">{title}</span>
        <span className="truncate text-xs text-muted" title={tooltip ?? subtitle}>
          {subtitle}
        </span>
      </div>
    </div>
  );
}
