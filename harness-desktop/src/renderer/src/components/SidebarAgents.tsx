import { Bot, ChevronDown, ChevronRight, Copy, Pencil, Plus, Trash2 } from 'lucide-react';
import type { AgentSummary } from '@shared/protocol';
import { SIDEBAR_WORKFLOWS } from '../lib/workflows';
import { agents, useAgents, useWorkspace, workspace } from '../store';
import { RowMenu } from './RowMenu';

const ICON_BUTTON =
  'grid size-6 flex-none place-items-center rounded-md text-muted hover:bg-active hover:text-fg';

/** The Agents button with the agents of the context under it, built as `SidebarWorkflows`. */
export function SidebarAgents() {
  const connected = useWorkspace((state) => state.connected);
  const collapsed = useWorkspace((state) => state.prefs.agentsCollapsed);
  const open = useAgents((state) => state.open);
  const list = useAgents((state) => state.agents);
  const editor = useAgents((state) => (state.open ? state.editor : null));
  const actions = agents.getState();
  const hidden = list.length - SIDEBAR_WORKFLOWS;

  return (
    <div className="flex flex-col gap-0.5">
      <div
        className={`flex items-center rounded-lg pr-1 text-fg-soft hover:bg-hover ${open ? 'bg-active' : ''}`}
      >
        <button
          type="button"
          disabled={!connected}
          aria-current={open ? 'page' : undefined}
          onClick={() => (open ? actions.hide() : void actions.show())}
          className="flex flex-1 items-center gap-2.5 px-2.5 py-2 text-left disabled:opacity-50"
        >
          <Bot size={16} aria-hidden="true" />
          <span>Agents</span>
          {collapsed && list.length > 0 && (
            <span className="text-xs text-muted">{list.length}</span>
          )}
        </button>
        {connected && (
          <button
            type="button"
            aria-label="Новый агент"
            title="Новый агент"
            onClick={() => actions.newAgent()}
            className={ICON_BUTTON}
          >
            <Plus size={14} aria-hidden="true" />
          </button>
        )}
        <button
          type="button"
          aria-label={collapsed ? 'Развернуть список агентов' : 'Свернуть список агентов'}
          aria-expanded={!collapsed}
          aria-controls="sidebar-agents"
          onClick={() => workspace.getState().toggleAgents()}
          className={ICON_BUTTON}
        >
          {collapsed ? (
            <ChevronRight size={14} aria-hidden="true" />
          ) : (
            <ChevronDown size={14} aria-hidden="true" />
          )}
        </button>
      </div>

      {!collapsed && (
        <ul id="sidebar-agents" aria-label="Агенты" className="flex flex-col gap-0.5">
          {connected && list.length === 0 && (
            <li>
              <button
                type="button"
                onClick={() => actions.newAgent()}
                className="flex w-full items-center gap-2 rounded-lg py-1.5 pr-2.5 pl-8 text-left text-[13px] text-muted hover:bg-hover hover:text-fg"
              >
                <Plus size={13} aria-hidden="true" />
                Создать агента
              </button>
            </li>
          )}
          {list.slice(0, SIDEBAR_WORKFLOWS).map((agent) => (
            <li key={`${agent.scope}:${agent.name}`}>
              <AgentRow
                agent={agent}
                current={
                  editor !== null &&
                  editor.revision !== null &&
                  editor.saved.name === agent.name &&
                  editor.scope === agent.scope
                }
              />
            </li>
          ))}
          {hidden > 0 && (
            <li>
              <button
                type="button"
                onClick={() => void actions.show()}
                className="w-full rounded-lg py-1.5 pr-2.5 pl-8 text-left text-[13px] text-accent hover:bg-hover"
              >
                Ещё {hidden} →
              </button>
            </li>
          )}
        </ul>
      )}
    </div>
  );
}

/** An agent: a click opens the form, `…` the other actions. */
function AgentRow({ agent, current }: { agent: AgentSummary; current: boolean }) {
  const actions = agents.getState();
  const broken = agent.error !== undefined;
  return (
    <div
      className={`group flex min-h-8 items-center gap-1.5 rounded-lg pr-1.5 hover:bg-hover ${current ? 'bg-active' : ''}`}
    >
      <button
        type="button"
        disabled={broken}
        aria-current={current ? 'page' : undefined}
        title={agent.error ?? agent.description ?? agent.name}
        onClick={() => actions.openAgent(agent)}
        className="flex min-w-0 flex-1 items-center gap-2 py-1.5 pl-8 text-left text-[13px] text-fg-soft disabled:text-muted"
      >
        <span className="min-w-0 flex-1 truncate">{agent.name}</span>
        {agent.scope === 'global' && (
          <span className="flex-none text-xs text-muted">
            {agent.overridden ? 'перекрыт' : 'глоб.'}
          </span>
        )}
        {broken ? (
          <span className="flex-none text-xs text-danger">не читается</span>
        ) : (
          agent.problems > 0 && (
            <span className="flex-none text-xs text-danger" title={`Проблем: ${agent.problems}`}>
              ⚠ {agent.problems}
            </span>
          )
        )}
      </button>
      <RowMenu
        label={`Действия с ${agent.name}`}
        alwaysVisible={current}
        items={[
          ...(broken
            ? []
            : [
                {
                  label: 'Открыть',
                  icon: <Pencil size={14} />,
                  onSelect: () => actions.openAgent(agent),
                },
                {
                  label: 'Дублировать',
                  icon: <Copy size={14} />,
                  onSelect: () => actions.copyAgent(agent),
                },
              ]),
          {
            label: 'Удалить…',
            icon: <Trash2 size={14} />,
            danger: true,
            onSelect: () => void actions.requestDelete(agent),
          },
        ]}
      />
    </div>
  );
}
