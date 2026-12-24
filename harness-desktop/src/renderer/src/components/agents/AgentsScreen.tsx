import { agents, useAgents, useWorkspace } from '../../store';
import { ErrorBanner } from '../ErrorBanner';
import { AgentForm } from './AgentForm';
import { AgentList } from './AgentList';

const button = 'h-8 rounded-lg border border-border-strong bg-raised px-3 hover:bg-active';

/** Middle column while Agents is open: the list or the form of one agent. */
export function AgentsScreen() {
  const editor = useAgents((state) => state.editor);
  const error = useAgents((state) => state.error);
  const busy = useAgents((state) => state.busy);
  const activeProject = useWorkspace((state) => state.prefs.activeProject);
  const project = useWorkspace((state) =>
    state.prefs.projects.find((item) => item.path === activeProject),
  );
  const actions = agents.getState();

  return (
    <main className="flex h-full min-w-0 flex-col" aria-label="Agents">
      {editor === null && (
        <header className="app-drag flex min-h-12 flex-none flex-wrap items-center gap-3 border-b border-border px-4 py-2">
          <h1 className="font-semibold">Agents</h1>
          <span className="rounded-md bg-active px-2 py-0.5 text-xs text-subtle">
            {project?.name ?? 'чаты'}
          </span>
          {busy && (
            <span className="text-xs text-muted" role="status">
              загрузка…
            </span>
          )}
          <span className="flex-1" />
          <button
            type="button"
            title="Сохранить один документ обо всех агентах"
            onClick={() => void actions.exportDocument()}
            className={button}
          >
            Описание агентов
          </button>
          <button
            type="button"
            title="Агент из .md-файла, в том числе из .claude/agents"
            onClick={() => void actions.importAgent()}
            className={button}
          >
            Импортировать
          </button>
          <button
            type="button"
            onClick={() => void actions.createAgent()}
            className="h-8 rounded-[9px] bg-accent px-3 font-semibold text-surface hover:bg-[#ebb574]"
          >
            Создать агента
          </button>
        </header>
      )}
      <ErrorBanner error={error} onDismiss={() => actions.dismiss()} />
      {editor !== null ? <AgentForm editor={editor} /> : <AgentList />}
    </main>
  );
}
