import type { McpServerStatus } from '@shared/mcp';
import type { Mode } from '@shared/protocol';
import { groupTools, toolLabel } from '../../lib/tools';
import { usePanel } from '../../store';
import { PanelCard } from './PanelCard';

const STATES: Readonly<Record<McpServerStatus['state'], { dot: string; text: string }>> = {
  connecting: { dot: 'bg-accent animate-pulse', text: 'подключается…' },
  connected: { dot: 'bg-ok', text: 'подключён' },
  failed: { dot: 'bg-danger', text: 'ошибка запуска' },
};

/** «Инструменты»: built-in tools and the MCP servers with their state. */
export function ToolsSection({ mode }: { mode: Mode }) {
  const tools = usePanel((state) => state.tools);
  const servers = usePanel((state) => state.mcpServers);
  const builtin = tools.filter((tool) => tool.source === 'builtin');

  return (
    <section className="flex flex-col gap-4.5" aria-label="Инструменты">
      {mode === 'chat' && (
        <p className="px-1 text-xs text-muted">
          Модель не умеет вызывать инструменты: выберите другую модель в композере.
        </p>
      )}
      {builtin.length === 0 ? (
        <p className="px-1 text-xs text-muted">Список инструментов пока не получен.</p>
      ) : (
        <PanelCard>
          {groupTools(builtin).map((group) => (
            <div key={group.title} className="px-3.5 py-2.5">
              <h3 className="flex justify-between text-fg">
                {group.title}
                <span className="text-[13px] text-subtle">{group.tools.length}</span>
              </h3>
              <ul className="flex flex-wrap gap-x-1 text-xs text-subtle" aria-label={group.title}>
                {group.tools.map((tool, index) => (
                  <li key={tool.name} title={`${tool.name}: ${tool.description}`}>
                    {toolLabel(tool.name)}
                    {index < group.tools.length - 1 && ','}
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </PanelCard>
      )}

      <PanelCard
        note={servers.length === 0 ? 'Добавьте серверы в конфигурацию harness.' : undefined}
      >
        <h3 className="flex justify-between px-3.5 py-2.5 text-fg">
          MCP-серверы
          <span className="text-[13px] text-subtle">{servers.length}</span>
        </h3>
        {servers.length > 0 && (
          <ul className="flex flex-col gap-0.5 px-1.5 py-1">
            {servers.map((server) => (
              <McpServerRow
                key={server.server}
                server={server}
                tools={tools
                  .filter((tool) => tool.server === server.server)
                  .map((tool) => toolLabel(tool.name))}
              />
            ))}
          </ul>
        )}
      </PanelCard>
    </section>
  );
}

function McpServerRow({ server, tools }: { server: McpServerStatus; tools: string[] }) {
  const state = STATES[server.state];
  const count = server.tools ?? tools.length;
  const details =
    server.state === 'failed'
      ? (server.error ?? state.text)
      : tools.length > 0
        ? tools.join('\n')
        : undefined;
  return (
    <li title={details} className="flex items-center gap-2.5 rounded-lg px-2 py-1.5 text-[13px]">
      <span aria-hidden="true" className={`size-2 flex-none rounded-full ${state.dot}`} />
      <span className="min-w-0 flex-1 truncate font-mono text-[13px] text-fg">{server.server}</span>
      <span
        className={`min-w-0 truncate text-xs ${server.state === 'failed' ? 'text-danger' : 'text-muted'}`}
      >
        {server.state === 'connected' ? `${state.text} · ${String(count)}` : state.text}
      </span>
    </li>
  );
}
