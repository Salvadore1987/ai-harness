import {
  ChevronDown,
  ChevronRight,
  FileCode,
  Globe,
  Pencil,
  Play,
  Plus,
  Trash2,
  Workflow,
} from 'lucide-react';
import type { WorkflowSummary } from '@shared/protocol';
import { sidebarWorkflows } from '../lib/workflows';
import { useWorkflows, useWorkspace, workflows, workspace } from '../store';
import type { LiveRun } from '../store/workflows';
import { contextCwd } from '../store/workspace';
import { RowMenu } from './RowMenu';

const ROW = 'flex min-h-8 items-center gap-1.5 rounded-lg pr-1.5 hover:bg-hover';
const ICON_BUTTON =
  'grid size-7 flex-none place-items-center rounded-md text-muted hover:bg-active hover:text-fg';

/** The Workflows button with the workflows of the context and their working runs under it. */
export function SidebarWorkflows() {
  const connected = useWorkspace((state) => state.connected);
  const collapsed = useWorkspace((state) => state.prefs.workflowsCollapsed);
  const folder = useWorkspace(contextCwd);
  const open = useWorkflows((state) => state.open);
  const list = useWorkflows((state) => state.workflows);
  const live = useWorkflows((state) => state.live);
  const editor = useWorkflows((state) => (state.open && state.run === null ? state.editor : null));
  const run = useWorkflows((state) => (state.open ? state.run : null));
  const shownRun = run?.runId;
  const actions = workflows.getState();
  const { shown, hidden, others } = sidebarWorkflows(list, live, folder);
  const liveShown = live.some((item) => item.runId === shownRun);
  // A finished run has no row of its own: its workflow stands for it.
  const isCurrent = (workflow: WorkflowSummary): boolean =>
    run === null
      ? editor !== null &&
        editor.revision !== null &&
        editor.saved.name === workflow.name &&
        editor.scope === workflow.scope
      : !liveShown &&
        run.cwd === folder &&
        run.workflowName === workflow.name &&
        (run.scope === undefined || run.scope === workflow.scope);
  // One mark: the row of what is open, or the button when no row stands for the screen.
  const marked =
    open && !liveShown && (collapsed || !shown.some(({ workflow }) => isCurrent(workflow)));

  const runRow = (run: LiveRun, label: string, indent: string) => (
    <li key={run.runId}>
      <button
        type="button"
        aria-current={shownRun === run.runId ? 'page' : undefined}
        title={`${run.workflowName} · ${run.project}: ${run.input}`}
        onClick={() => void actions.showRun(run.runId)}
        className={`flex w-full items-center gap-2 rounded-lg py-1.5 pr-2.5 ${indent} text-left text-[13px] text-fg-soft hover:bg-hover ${
          shownRun === run.runId ? 'bg-active' : ''
        }`}
      >
        <span
          aria-hidden="true"
          className={`size-1.5 flex-none rounded-full ${
            run.status === 'waiting' ? 'bg-accent' : 'animate-pulse bg-ok'
          }`}
        />
        <span className="min-w-0 flex-1 truncate">{label}</span>
        <span
          className={`flex-none text-xs ${run.status === 'waiting' ? 'text-accent' : 'text-ok'}`}
        >
          {run.status === 'waiting' ? 'ждёт решения' : 'идёт'}
        </span>
      </button>
    </li>
  );
  const elsewhere = (run: LiveRun) =>
    run.cwd === folder ? run.workflowName : `${run.workflowName} · ${run.project}`;

  return (
    <div className="flex flex-col gap-0.5">
      <div
        className={`flex items-center rounded-lg pr-1 text-fg-soft hover:bg-hover ${marked ? 'bg-active' : ''}`}
      >
        <button
          type="button"
          disabled={!connected}
          aria-current={marked ? 'page' : undefined}
          onClick={() => (open ? actions.hide() : void actions.show())}
          className="flex flex-1 items-center gap-2.5 px-2.5 py-2 text-left disabled:opacity-50"
        >
          <Workflow size={16} aria-hidden="true" />
          <span>Сценарии</span>
          {collapsed && list.length > 0 && (
            <span className="text-xs text-muted">{list.length}</span>
          )}
        </button>
        {connected && (
          <button
            type="button"
            aria-label="Новый сценарий"
            title="Новый сценарий"
            onClick={() => actions.newWorkflow()}
            className={ICON_BUTTON}
          >
            <Plus size={14} aria-hidden="true" />
          </button>
        )}
        <button
          type="button"
          aria-label={collapsed ? 'Развернуть список сценариев' : 'Свернуть список сценариев'}
          aria-expanded={!collapsed}
          aria-controls="sidebar-workflows"
          onClick={() => workspace.getState().toggleWorkflows()}
          className={ICON_BUTTON}
        >
          {collapsed ? (
            <ChevronRight size={14} aria-hidden="true" />
          ) : (
            <ChevronDown size={14} aria-hidden="true" />
          )}
        </button>
      </div>

      {collapsed ? (
        live.length > 0 && (
          <ul id="sidebar-workflows" aria-label="Идущие запуски" className="flex flex-col gap-0.5">
            {live.map((run) => runRow(run, elsewhere(run), 'pl-8'))}
          </ul>
        )
      ) : (
        <ul id="sidebar-workflows" aria-label="Сценарии" className="flex flex-col gap-0.5">
          {connected && list.length === 0 && (
            <li>
              <button
                type="button"
                onClick={() => actions.newWorkflow()}
                className="flex w-full items-center gap-2 rounded-lg py-1.5 pr-2.5 pl-8 text-left text-[13px] text-muted hover:bg-hover hover:text-fg"
              >
                <Plus size={13} aria-hidden="true" />
                Создать сценарий
              </button>
            </li>
          )}
          {shown.map(({ workflow, runs }) => (
            <li key={`${workflow.scope}:${workflow.name}`}>
              <WorkflowRow workflow={workflow} current={isCurrent(workflow)} />
              {runs.length > 0 && (
                <ul
                  aria-label={`Идущие запуски ${workflow.name}`}
                  className="flex flex-col gap-0.5"
                >
                  {runs.map((run) => runRow(run, run.input, 'pl-11'))}
                </ul>
              )}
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
          {others.map((run) => runRow(run, elsewhere(run), 'pl-8'))}
        </ul>
      )}
    </div>
  );
}

/** A workflow: a click opens the editor, ▶ the start dialog, `…` the other actions. */
function WorkflowRow({ workflow, current }: { workflow: WorkflowSummary; current: boolean }) {
  const actions = workflows.getState();
  const broken = workflow.error !== undefined;
  return (
    <div className={`group ${ROW} ${current ? 'bg-active' : ''}`}>
      <button
        type="button"
        disabled={broken}
        aria-current={current ? 'page' : undefined}
        title={workflow.error ?? workflow.description ?? workflow.name}
        onClick={() => actions.openWorkflow(workflow)}
        className="flex min-w-0 flex-1 items-center gap-2 py-1.5 pl-8 text-left text-[13px] text-fg-soft disabled:text-muted"
      >
        <span className="min-w-0 flex-1 truncate">{workflow.name}</span>
        {workflow.scope === 'global' && <span className="sr-only">глобальный</span>}
        {broken ? (
          <span className="flex-none text-xs text-danger">не читается</span>
        ) : (
          workflow.problems > 0 && (
            <span
              className="flex-none text-xs text-danger"
              title={`Проблем в графе: ${workflow.problems}`}
            >
              ⚠ {workflow.problems}
            </span>
          )
        )}
      </button>
      {!broken && (
        <button
          type="button"
          aria-label={`Запустить ${workflow.name}`}
          title="Запустить…"
          onClick={() => actions.startWorkflow(workflow)}
          className={`${ICON_BUTTON} text-ok opacity-0 group-focus-within:opacity-100 group-hover:opacity-100 focus-visible:opacity-100`}
        >
          <Play size={13} aria-hidden="true" />
        </button>
      )}
      <div className="relative flex-none">
        {workflow.scope === 'global' && !current && (
          <Globe
            size={14}
            aria-hidden="true"
            className="pointer-events-none absolute inset-0 m-auto text-muted group-focus-within:opacity-0 group-hover:opacity-0"
          />
        )}
        <RowMenu
          label={`Действия с ${workflow.name}`}
          alwaysVisible={current}
          items={[
            ...(broken
              ? []
              : [
                  {
                    label: 'Запустить…',
                    icon: <Play size={14} />,
                    onSelect: () => actions.startWorkflow(workflow),
                  },
                  {
                    label: 'Открыть в редакторе',
                    icon: <Pencil size={14} />,
                    onSelect: () => actions.openWorkflow(workflow),
                  },
                  {
                    label: 'Показать YAML',
                    icon: <FileCode size={14} />,
                    onSelect: () => actions.openWorkflow(workflow, 'yaml'),
                  },
                ]),
            {
              label: 'Удалить…',
              icon: <Trash2 size={14} />,
              danger: true,
              onSelect: () => actions.requestDeleteWorkflow(workflow),
            },
          ]}
        />
      </div>
    </div>
  );
}
