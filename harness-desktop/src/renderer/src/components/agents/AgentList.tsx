import { Copy, Pencil, Trash2 } from 'lucide-react';
import { agents, useAgents } from '../../store';
import { RowMenu } from '../RowMenu';

const tag = 'flex-none rounded-md bg-active px-2 py-0.5 text-xs whitespace-nowrap text-subtle';

/** Agents of the context; an agent opens in the form, `…` copies or deletes it. */
export function AgentList() {
  const list = useAgents((state) => state.agents);
  const actions = agents.getState();

  return (
    <div className="thin-scroll flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto px-5 py-4">
      {list.length === 0 && (
        <p className="text-[13px] text-muted">
          Агентов пока нет. Создайте агента, импортируйте его из файла или положите .md-файл в
          .harness/agents проекта или в agents папки harness.
        </p>
      )}
      <ul className="flex flex-col gap-2" aria-label="Агенты">
        {list.map((agent) => (
          <li
            key={`${agent.scope}:${agent.name}`}
            className="flex items-center gap-2 rounded-[10px] border border-border bg-raised pr-2.5 hover:border-[#555]"
          >
            <button
              type="button"
              disabled={agent.error !== undefined}
              onClick={() => void actions.editAgent(agent)}
              className="flex min-w-0 flex-1 items-center gap-3 rounded-[10px] py-2.5 pl-3.5 text-left"
            >
              <div className="min-w-0 flex-1">
                <b>{agent.name}</b>
                <div className="truncate text-[13px] text-muted">
                  {agent.error ?? agent.description ?? ''}
                </div>
              </div>
              <span className={tag}>{agent.scope === 'project' ? 'проект' : 'глобальный'}</span>
              {agent.overridden && (
                <span className={tag} title="В этом проекте работает его агент с тем же именем">
                  перекрыт
                </span>
              )}
              {agent.error !== undefined ? (
                <span className="flex-none text-[13px] text-danger">не читается</span>
              ) : (
                agent.problems > 0 && (
                  <span className="flex-none text-[13px] text-danger">
                    ⚠ проблем: {agent.problems}
                  </span>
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
        ))}
      </ul>
    </div>
  );
}
