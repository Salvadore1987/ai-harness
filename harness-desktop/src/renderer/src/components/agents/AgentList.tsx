import { Bot, Copy, Pencil, Trash2 } from 'lucide-react';
import type { AgentSummary } from '@shared/protocol';
import { agents, useAgents } from '../../store';
import { ListColumn, ListGroup } from '../ListGroup';
import { RowMenu } from '../RowMenu';

/** Agents of the context by scope; an agent opens in the form, `…` copies or deletes it. */
export function AgentList() {
  const list = useAgents((state) => state.agents);
  const groups = [
    { title: 'В проекте', items: list.filter((agent) => agent.scope === 'project') },
    { title: 'Глобальные', items: list.filter((agent) => agent.scope === 'global') },
  ];

  return (
    <ListColumn>
      {list.length === 0 && (
        <p className="text-[13px] text-muted">
          Агентов пока нет. Создайте агента, импортируйте его из файла или положите .md-файл в
          .harness/agents проекта или в agents папки harness.
        </p>
      )}
      {groups.map(
        ({ title, items }) =>
          items.length > 0 && (
            <ListGroup key={title} title={title}>
              {items.map((agent) => (
                <AgentItem key={agent.name} agent={agent} />
              ))}
            </ListGroup>
          ),
      )}
    </ListColumn>
  );
}

function AgentItem({ agent }: { agent: AgentSummary }) {
  const actions = agents.getState();
  return (
    <li className="flex items-center gap-2 pr-3 hover:bg-hover">
      <button
        type="button"
        disabled={agent.error !== undefined}
        onClick={() => void actions.editAgent(agent)}
        className="flex min-w-0 flex-1 items-center gap-3.5 py-3 pl-4 text-left"
      >
        <Bot size={18} aria-hidden="true" className="flex-none text-subtle" />
        <div className="min-w-0 flex-1">
          <b className="block truncate font-semibold">{agent.name}</b>
          <div className="truncate text-[13px] text-subtle">
            {agent.error ?? agent.description ?? ''}
          </div>
        </div>
        {agent.overridden && (
          <span
            className="flex-none rounded-md bg-active px-2 py-0.5 text-xs text-subtle"
            title="В этом проекте работает его агент с тем же именем"
          >
            перекрыт
          </span>
        )}
        {agent.error !== undefined ? (
          <span className="flex-none text-[13px] text-danger">не читается</span>
        ) : (
          agent.problems > 0 && (
            <span className="flex-none text-[13px] text-danger">⚠ проблем: {agent.problems}</span>
          )
        )}
      </button>
      <RowMenu
        label={`Действия с ${agent.name}`}
        alwaysVisible
        items={[
          ...(agent.error !== undefined
            ? []
            : [
                {
                  label: 'Открыть',
                  icon: <Pencil size={14} />,
                  onSelect: () => void actions.editAgent(agent),
                },
                {
                  label: 'Дублировать',
                  icon: <Copy size={14} />,
                  onSelect: () => void actions.duplicateAgent(agent),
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
    </li>
  );
}
