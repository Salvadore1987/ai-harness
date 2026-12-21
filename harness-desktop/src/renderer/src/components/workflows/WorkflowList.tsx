import { Pencil, Trash2 } from 'lucide-react';
import type { WorkflowRunSummary } from '@shared/protocol';
import { relativeTime } from '../../lib/time';
import { runStatusText } from '../../lib/workflows';
import { useWorkflows, workflows } from '../../store';

const TONE: Record<WorkflowRunSummary['status'], string> = {
  running: 'text-accent',
  waiting: 'text-accent',
  completed: 'text-ok',
  failed: 'text-danger',
  cancelled: 'text-muted',
  interrupted: 'text-muted',
};

/** Workflows of the context and their runs, newest first. */
export function WorkflowList() {
  const definitions = useWorkflows((state) => state.workflows);
  const runs = useWorkflows((state) => state.runs);
  const actions = workflows.getState();

  return (
    <div className="thin-scroll flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto p-4">
      <h2 className="text-xs text-muted">Определения</h2>
      {definitions.length === 0 && (
        <p className="text-[13px] text-muted">
          Workflow пока нет. Создайте его кнопкой «Новый workflow» или положите YAML-файл в
          .harness/workflows проекта или в workflows папки harness.
        </p>
      )}
      <ul className="flex flex-col gap-1.5" aria-label="Определения">
        {definitions.map((item) => (
          <li
            key={`${item.scope}:${item.name}`}
            className="flex items-center gap-3 rounded-[10px] border border-border px-3 py-2.5"
          >
            <div className="min-w-0 flex-1">
              <div className="font-semibold">{item.name}</div>
              <div className="truncate text-[13px] text-muted">
                {item.error ?? item.description ?? ''}
              </div>
            </div>
            <span className="rounded-md bg-[#262626] px-2 py-0.5 text-xs text-subtle">
              {item.scope === 'project' ? 'проект' : 'глобальный'}
            </span>
            {item.problems > 0 && (
              <span className="text-xs text-danger">проблем: {item.problems}</span>
            )}
            <button
              type="button"
              disabled={item.error !== undefined}
              aria-label={`Изменить ${item.name}`}
              title="Изменить"
              onClick={() => void actions.editWorkflow(item)}
              className="grid size-8 place-items-center rounded-lg text-muted hover:bg-active hover:text-fg disabled:opacity-40"
            >
              <Pencil size={15} aria-hidden="true" />
            </button>
            <button
              type="button"
              aria-label={`Удалить ${item.name}`}
              title="Удалить workflow"
              onClick={() => actions.requestDeleteWorkflow(item)}
              className="grid size-8 place-items-center rounded-lg text-muted hover:bg-active hover:text-fg"
            >
              <Trash2 size={15} aria-hidden="true" />
            </button>
            <button
              type="button"
              disabled={item.error !== undefined || item.problems > 0}
              aria-label={`Запустить ${item.name}`}
              onClick={() => void actions.prepareLaunch(item)}
              className="h-8 rounded-[9px] bg-accent px-3 font-semibold text-surface hover:bg-[#ebb574] disabled:opacity-40"
            >
              Запустить
            </button>
          </li>
        ))}
      </ul>

      <h2 className="mt-3 text-xs text-muted">Запуски</h2>
      {runs.length === 0 && <p className="text-[13px] text-muted">Запусков пока нет</p>}
      <ul className="flex flex-col gap-1.5" aria-label="Запуски">
        {runs.map((run) => (
          <li key={run.runId} className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => void actions.openRun(run.runId)}
              className="flex min-w-0 flex-1 items-center gap-3 rounded-[10px] border border-border px-3 py-2.5 text-left hover:bg-hover"
            >
              <div className="min-w-0 flex-1">
                <div className="truncate font-semibold">{run.input}</div>
                <div className="text-[13px] text-muted">
                  {run.workflowName} · {relativeTime(run.startedAt)}
                </div>
              </div>
              <span className={`text-[13px] ${TONE[run.status]}`}>{runStatusText(run.status)}</span>
            </button>
            <button
              type="button"
              aria-label={`Удалить запуск ${run.input}`}
              title="Удалить запуск"
              disabled={run.status === 'running'}
              onClick={() => actions.requestDeleteRun(run)}
              className="grid size-8 place-items-center rounded-lg text-muted hover:bg-active hover:text-fg disabled:opacity-40"
            >
              <Trash2 size={15} aria-hidden="true" />
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
