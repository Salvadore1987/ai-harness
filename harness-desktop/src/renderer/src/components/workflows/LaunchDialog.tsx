import { useState } from 'react';
import type { Workflow } from '@shared/protocol';
import { toolLabel } from '../../lib/tools';
import { launchSummary } from '../../lib/workflows';
import { useWorkflows, workflows } from '../../store';

/** Task of the run and what it will do with the project, before anything is sent. */
export function LaunchDialog({ workflow }: { workflow: Workflow }) {
  const [input, setInput] = useState('');
  const busy = useWorkflows((state) => state.busy);
  const actions = workflows.getState();
  if (workflow.definition === undefined) {
    return null;
  }
  const summary = launchSummary(workflow.definition);
  const warnings = workflow.problems;

  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-black/45 p-5">
      <form
        role="dialog"
        aria-modal="true"
        aria-labelledby="launch-title"
        onKeyDown={(event) => {
          if (event.key === 'Escape') {
            event.preventDefault();
            actions.closeLaunch();
          }
        }}
        onSubmit={(event) => {
          event.preventDefault();
          void actions.launchRun(input.trim());
        }}
        className="flex w-full max-w-lg flex-col gap-3 rounded-[14px] border border-border-strong bg-raised p-5 shadow-2xl shadow-black/50"
      >
        <h2 id="launch-title" className="text-base font-semibold">
          Запустить {workflow.name}
        </h2>
        <label className="flex flex-col gap-1.5 text-[13px] text-subtle">
          Задача
          <textarea
            autoFocus
            required
            rows={3}
            value={input}
            onChange={(event) => setInput(event.target.value)}
            className="rounded-[9px] border border-border-strong bg-surface p-2 text-sm text-fg"
          />
        </label>
        <section className="rounded-[10px] border border-border p-3" aria-labelledby="launch-data">
          <h3 id="launch-data" className="mb-1 text-[13px] font-semibold">
            Куда уйдут данные проекта
          </h3>
          {summary.providers.length === 0 && (
            <p className="text-[13px] text-muted">Никуда: в workflow нет агентов</p>
          )}
          {summary.providers.map(({ provider, nodes }) => (
            <p key={provider} className="text-[13px]">
              <span className="text-accent">{provider}</span>: {nodes.join(', ')}
            </p>
          ))}
        </section>
        <section className="rounded-[10px] border border-border p-3" aria-labelledby="launch-write">
          <h3 id="launch-write" className="mb-1 text-[13px] font-semibold">
            Кто может менять файлы и выполнять команды
          </h3>
          {summary.writers.length === 0 ? (
            <p className="text-[13px] text-muted">Никто: узлы только читают</p>
          ) : (
            summary.writers.map(({ node, tools }) => (
              <p key={node} className="text-[13px] text-accent">
                {node}:{' '}
                {tools.map((tool, index) => (
                  <span key={tool} title={tool}>
                    {index === 0 ? '' : ', '}
                    {toolLabel(tool)}
                  </span>
                ))}
              </p>
            ))
          )}
        </section>
        {warnings.map((problem) => (
          <p key={`${problem.kind}:${problem.node ?? ''}`} className="text-[13px] text-accent">
            {problem.node === undefined ? '' : `${problem.node}: `}
            {problem.message}
          </p>
        ))}
        <p className="text-[13px] text-muted">
          Узлы вызывают инструменты без вопросов. Пока агенты работают, писать в чат нельзя; запуск
          можно отменить и продолжить.
        </p>
        <div className="flex justify-end gap-2">
          <button
            type="button"
            onClick={() => actions.closeLaunch()}
            className="h-9 rounded-[9px] border border-[#3a3a3a] px-3.5 hover:bg-active"
          >
            Отмена
          </button>
          <button
            type="submit"
            disabled={busy || input.trim() === ''}
            className="h-9 rounded-[9px] bg-accent px-3.5 font-semibold text-surface hover:bg-[#ebb574] disabled:opacity-40"
          >
            Запустить
          </button>
        </div>
      </form>
    </div>
  );
}
