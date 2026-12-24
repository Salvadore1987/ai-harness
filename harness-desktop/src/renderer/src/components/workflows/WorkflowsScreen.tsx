import { useWorkflows, useWorkspace, workflows } from '../../store';
import { ErrorBanner } from '../ErrorBanner';
import { LaunchDialog } from './LaunchDialog';
import { RunView } from './RunView';
import { WorkflowEditor } from './WorkflowEditor';
import { WorkflowList } from './WorkflowList';

/** Middle column while Workflows is open: the list or a run, and the start dialog. */
export function WorkflowsScreen() {
  const run = useWorkflows((state) => state.run);
  const editor = useWorkflows((state) => state.editor);
  const launch = useWorkflows((state) => state.launch);
  const error = useWorkflows((state) => state.error);
  const busy = useWorkflows((state) => state.busy);
  const activeProject = useWorkspace((state) => state.prefs.activeProject);
  const project = useWorkspace((state) =>
    state.prefs.projects.find((item) => item.path === activeProject),
  );

  return (
    <main className="flex h-full min-w-0 flex-col" aria-label="Workflows">
      {run === null && editor === null ? (
        <header className="app-drag flex h-12 flex-none items-center gap-3 border-b border-border px-4">
          <h1 className="font-semibold">Workflows</h1>
          <span className="rounded-md bg-active px-2 py-0.5 text-xs text-subtle">
            {project?.name ?? 'чаты'}
          </span>
          <span className="flex-1" />
          <button
            type="button"
            onClick={() => void workflows.getState().createWorkflow()}
            className="h-8 rounded-[9px] bg-accent px-3 font-semibold text-surface hover:bg-[#ebb574]"
          >
            Создать workflow
          </button>
          {busy && (
            <span className="text-xs text-muted" role="status">
              загрузка…
            </span>
          )}
        </header>
      ) : null}
      <ErrorBanner error={error} onDismiss={() => workflows.getState().dismiss()} />
      {/* A run opened from the sidebar covers the editor; «Назад» returns to it. */}
      {run !== null ? (
        <RunView run={run} />
      ) : editor !== null ? (
        <WorkflowEditor editor={editor} />
      ) : (
        <WorkflowList />
      )}
      {launch !== null && <LaunchDialog workflow={launch} />}
    </main>
  );
}
