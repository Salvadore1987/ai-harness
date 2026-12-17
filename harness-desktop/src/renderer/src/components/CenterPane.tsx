import { FolderPlus, PanelRightOpen, X } from 'lucide-react';
import { useConnection } from '../store/connection';
import { useWorkspace, workspace } from '../store';
import { shortModelName } from '../lib/models';
import { ChatView } from './chat/ChatView';
import { Composer } from './chat/Composer';
import { ConnectionStatus } from './ConnectionStatus';
import { HarnessMark } from './HarnessMark';

/** Middle column: session header, the chat and the message field. */
export function CenterPane() {
  const status = useConnection((state) => state.status);
  const prefs = useWorkspace((state) => state.prefs);
  const session = useWorkspace((state) => state.session);
  const sessions = useWorkspace((state) => state.sessions);
  const error = useWorkspace((state) => state.error);
  const busy = useWorkspace((state) => state.busy);
  const panelVisible = useWorkspace((state) => state.prefs.layout.rightVisible);

  const stored = sessions.find((item) => item.sessionId === session?.sessionId);
  const title =
    (session?.sessionId != null ? prefs.titles[session.sessionId] : undefined) ??
    stored?.title ??
    session?.title ??
    'Новая сессия';
  const project = prefs.projects.find((item) => item.path === prefs.activeProject);

  return (
    <main className="flex h-full min-w-0 flex-col">
      <header className="app-drag flex h-12 flex-none items-center gap-3 border-b border-border px-4">
        {project !== undefined && (
          <>
            <h1 className="truncate font-semibold">{title}</h1>
            <span
              className="truncate rounded-md bg-[#262626] px-2 py-0.5 font-mono text-xs text-subtle"
              title={project.path}
            >
              {project.path}
            </span>
          </>
        )}
        <span className="flex-1" />
        {busy && (
          <span className="text-xs text-muted" role="status">
            загрузка…
          </span>
        )}
        {!panelVisible && (
          <button
            type="button"
            aria-label="Показать панель"
            title="Показать панель (⌘B)"
            onClick={() => workspace.getState().toggleRightPanel()}
            className="grid size-8 place-items-center rounded-lg text-muted hover:bg-active hover:text-fg"
          >
            <PanelRightOpen size={16} aria-hidden="true" />
          </button>
        )}
      </header>

      {error !== null && (
        <div
          role="alert"
          className="mx-4 mt-3 flex items-start gap-3 rounded-[10px] border border-danger/40 bg-danger/10 px-3 py-2 text-[13px] text-[#f5b3a4]"
        >
          <span className="flex-1">{error}</span>
          <button
            type="button"
            aria-label="Скрыть ошибку"
            onClick={() => workspace.getState().dismissError()}
            className="grid size-6 flex-none place-items-center rounded-md hover:bg-danger/20"
          >
            <X size={14} aria-hidden="true" />
          </button>
        </div>
      )}

      {status.state !== 'ready' || project === undefined ? (
        <div className="flex min-h-0 flex-1 items-center justify-center p-6">
          {status.state !== 'ready' ? <ConnectionStatus status={status} /> : <Welcome />}
        </div>
      ) : (
        <>
          <ChatView
            intro={
              session === null ? null : (
                <>
                  Проект <span className="font-mono text-fg-soft">{project.name}</span>, модель{' '}
                  <span className="font-mono text-fg-soft" title={session.model}>
                    {shortModelName(session.model)}
                  </span>{' '}
                  через {session.provider}, режим {session.mode}.
                </>
              )
            }
          />
          <Composer />
        </>
      )}
    </main>
  );
}

function Welcome() {
  return (
    <div className="flex max-w-sm flex-col items-center gap-3.5 text-center">
      <HarnessMark size={40} />
      <h2 className="text-xl font-semibold">Добро пожаловать в Harness</h2>
      <p className="text-subtle">
        Выберите папку проекта: в ней агент будет читать и менять файлы, а сессии сохранятся
        отдельно для каждого проекта.
      </p>
      <button
        type="button"
        onClick={() => void workspace.getState().addProject()}
        className="mt-1 flex h-9 items-center gap-2 rounded-[9px] bg-accent px-3.5 font-semibold text-surface hover:bg-[#ebb574]"
      >
        <FolderPlus size={16} aria-hidden="true" />
        Добавить проект
      </button>
    </div>
  );
}
