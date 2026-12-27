import { Workflow } from 'lucide-react';
import type { WorkflowRunSummary, WorkflowSummary } from '@shared/protocol';
import { relativeTime } from '../../lib/time';
import { formatDuration } from '../../lib/tools';
import { RUN_TONE, runStatusText } from '../../lib/workflows';
import { useWorkflows, useWorkspace, workflows } from '../../store';
import { contextCwd } from '../../store/workspace';
import { ListColumn, ListGroup } from '../ListGroup';

const item = 'flex w-full items-center gap-3.5 px-4 py-3 text-left enabled:hover:bg-hover';

/** `Готово за 9 мин`: a finished run says how long it took. */
function runNote(run: WorkflowRunSummary): string {
  if (run.status !== 'completed' || run.finishedAt === undefined) {
    return runStatusText(run.status);
  }
  const took = new Date(run.finishedAt).getTime() - new Date(run.startedAt).getTime();
  return Number.isNaN(took) ? 'Готово' : `Готово за ${formatDuration(took)}`;
}

/** Workflows of the context by scope and their runs, newest first; a workflow opens in the editor. */
export function WorkflowList() {
  const definitions = useWorkflows((state) => state.workflows);
  const runs = useWorkflows((state) => state.runs);
  const live = useWorkflows((state) => state.live);
  const folder = useWorkspace(contextCwd);
  const elsewhere = live.filter((run) => run.cwd !== folder);
  const groups = [
    { title: 'В проекте', items: definitions.filter((item) => item.scope === 'project') },
    { title: 'Глобальные', items: definitions.filter((item) => item.scope === 'global') },
  ];

  return (
    <ListColumn>
      {definitions.length === 0 && (
        <p className="text-[13px] text-muted">
          Сценариев пока нет. Создайте сценарий кнопкой «Создать сценарий» или положите YAML-файл в
          .harness/workflows проекта или в workflows папки harness.
        </p>
      )}
      {groups.map(
        ({ title, items }) =>
          items.length > 0 && (
            <ListGroup key={title} title={title}>
              {items.map((workflow) => (
                <WorkflowItem key={workflow.name} workflow={workflow} />
              ))}
            </ListGroup>
          ),
      )}
      {runs.length === 0 && elsewhere.length === 0 ? (
        <p className="text-[13px] text-muted">Запусков пока нет</p>
      ) : (
        <ListGroup title="Запуски">
          {elsewhere.map((run) => (
            <RunItem key={run.runId} run={run} project={run.project} />
          ))}
          {runs.map((run) => (
            <RunItem key={run.runId} run={run} />
          ))}
        </ListGroup>
      )}
    </ListColumn>
  );
}

function WorkflowItem({ workflow }: { workflow: WorkflowSummary }) {
  return (
    <li>
      <button
        type="button"
        disabled={workflow.error !== undefined}
        onClick={() => void workflows.getState().editWorkflow(workflow)}
        className={item}
      >
        <Workflow size={18} aria-hidden="true" className="flex-none text-subtle" />
        <div className="min-w-0 flex-1">
          <b className="block truncate font-semibold">{workflow.name}</b>
          <div className="truncate text-[13px] text-subtle">
            {workflow.error ?? workflow.description ?? ''}
          </div>
        </div>
        {workflow.problems > 0 && (
          <span className="flex-none text-[13px] text-danger">⚠ проблем: {workflow.problems}</span>
        )}
      </button>
    </li>
  );
}

/** A run; `project` names the project of a run started elsewhere. */
function RunItem({ run, project }: { run: WorkflowRunSummary; project?: string }) {
  return (
    <li>
      <button
        type="button"
        onClick={() => void workflows.getState().openRun(run.runId)}
        className={item}
      >
        <div className="min-w-0 flex-1">
          <b className="block truncate font-semibold">{run.input}</b>
          <div className="truncate text-[13px] text-subtle">
            {run.workflowName} · начат {relativeTime(run.startedAt)}
          </div>
        </div>
        {project !== undefined && (
          <span
            className="flex-none rounded-md bg-active px-2 py-0.5 text-xs text-subtle"
            title="Запуск в другом проекте"
          >
            {project}
          </span>
        )}
        <span className={`flex-none text-[13px] ${RUN_TONE[run.status]}`}>{runNote(run)}</span>
      </button>
    </li>
  );
}
