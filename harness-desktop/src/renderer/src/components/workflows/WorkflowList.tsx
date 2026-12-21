import type { WorkflowRunSummary } from '@shared/protocol';
import { relativeTime } from '../../lib/time';
import { formatDuration } from '../../lib/tools';
import { RUN_TONE, runStatusText } from '../../lib/workflows';
import { useWorkflows, useWorkspace, workflows } from '../../store';
import { contextCwd } from '../../store/workspace';

const item =
  'flex w-full flex-wrap items-center gap-3 rounded-[10px] border border-border bg-raised px-3.5 py-2.5 text-left hover:border-[#555] disabled:hover:border-border';
const tag = 'rounded-md bg-active px-2 py-0.5 text-xs whitespace-nowrap text-subtle';

/** `готово за 9 мин`: a finished run says how long it took. */
function runNote(run: WorkflowRunSummary): string {
  if (run.status !== 'completed' || run.finishedAt === undefined) {
    return runStatusText(run.status);
  }
  const took = new Date(run.finishedAt).getTime() - new Date(run.startedAt).getTime();
  return Number.isNaN(took) ? 'готово' : `готово за ${formatDuration(took)}`;
}

/** Workflows of the context and their runs, newest first; a workflow opens in the editor. */
export function WorkflowList() {
  const definitions = useWorkflows((state) => state.workflows);
  const runs = useWorkflows((state) => state.runs);
  const live = useWorkflows((state) => state.live);
  const folder = useWorkspace(contextCwd);
  const elsewhere = live.filter((run) => run.cwd !== folder);
  const actions = workflows.getState();

  return (
    <div className="thin-scroll flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto px-5 py-4">
      {definitions.length === 0 && (
        <p className="text-[13px] text-muted">
          Workflow пока нет. Создайте его кнопкой «Создать workflow» или положите YAML-файл в
          .harness/workflows проекта или в workflows папки harness.
        </p>
      )}
      <ul className="flex flex-col gap-2" aria-label="Workflow">
        {definitions.map((workflow) => (
          <li key={`${workflow.scope}:${workflow.name}`}>
            <button
              type="button"
              disabled={workflow.error !== undefined}
              onClick={() => void actions.editWorkflow(workflow)}
              className={item}
            >
              <div className="min-w-0 flex-[1_1_220px]">
                <b>{workflow.name}</b>
                <div className="truncate text-[13px] text-muted">
                  {workflow.error ?? workflow.description ?? ''}
                </div>
              </div>
              <span className={tag}>{workflow.scope === 'project' ? 'проект' : 'глобальный'}</span>
              {workflow.problems > 0 && (
                <span className="text-[13px] text-danger">проблем: {workflow.problems}</span>
              )}
            </button>
          </li>
        ))}
      </ul>

      <h2 className="mt-3.5 text-sm font-semibold">Запуски</h2>
      {runs.length === 0 && elsewhere.length === 0 && (
        <p className="text-[13px] text-muted">Запусков пока нет</p>
      )}
      <ul className="flex flex-col gap-2" aria-label="Запуски">
        {elsewhere.map((run) => (
          <li key={run.runId}>
            <button type="button" onClick={() => void actions.openRun(run.runId)} className={item}>
              <div className="min-w-0 flex-[1_1_220px]">
                <b className="block truncate">{run.input}</b>
                <div className="text-[13px] text-muted">
                  {run.workflowName} · начат {relativeTime(run.startedAt)}
                </div>
              </div>
              <span className={tag} title="Запуск в другом проекте">
                {run.project}
              </span>
              <span className={`text-[13px] ${RUN_TONE[run.status]}`}>{runNote(run)}</span>
            </button>
          </li>
        ))}
        {runs.map((run) => (
          <li key={run.runId}>
            <button type="button" onClick={() => void actions.openRun(run.runId)} className={item}>
              <div className="min-w-0 flex-[1_1_220px]">
                <b className="block truncate">{run.input}</b>
                <div className="text-[13px] text-muted">
                  {run.workflowName} · начат {relativeTime(run.startedAt)}
                </div>
              </div>
              <span className={`text-[13px] ${RUN_TONE[run.status]}`}>{runNote(run)}</span>
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
