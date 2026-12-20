import { FileDown, PanelRightOpen, X } from 'lucide-react';
import { useConnection } from '../store/connection';
import { exporter, useWorkspace, workspace } from '../store';
import { KnowledgeSwitch, MemorySwitch } from './SessionSwitch';
import { shortModelName } from '../lib/models';
import { ChatView } from './chat/ChatView';
import { Composer } from './chat/Composer';
import { ConnectionStatus } from './ConnectionStatus';

const isMac = navigator.userAgent.includes('Macintosh');

/** Middle column: session header, the chat and the message field. */
export function CenterPane() {
  const status = useConnection((state) => state.status);
  const prefs = useWorkspace((state) => state.prefs);
  const session = useWorkspace((state) => state.session);
  const sessionsByCwd = useWorkspace((state) => state.sessionsByCwd);
  const error = useWorkspace((state) => state.error);
  const busy = useWorkspace((state) => state.busy);
  const panelVisible = useWorkspace((state) => state.prefs.layout.rightVisible);

  const stored =
    session === null
      ? undefined
      : sessionsByCwd[session.cwd]?.find((item) => item.sessionId === session.sessionId);
  const project = prefs.projects.find((item) => item.path === prefs.activeProject);
  const title =
    (session?.sessionId != null ? prefs.titles[session.sessionId] : undefined) ??
    stored?.title ??
    session?.title ??
    (project === undefined ? 'Новый чат' : 'Новая сессия');

  return (
    <main className="flex h-full min-w-0 flex-col">
      <header className="app-drag flex h-12 flex-none items-center gap-3 border-b border-border px-4">
        {session !== null && <h1 className="truncate font-semibold">{title}</h1>}
        {session !== null && project !== undefined && (
          <span
            className="truncate rounded-md bg-[#262626] px-2 py-0.5 font-mono text-xs text-subtle"
            title={project.path}
          >
            {project.path}
          </span>
        )}
        <span className="flex-1" />
        {busy && (
          <span className="text-xs text-muted" role="status">
            загрузка…
          </span>
        )}
        <MemorySwitch />
        <KnowledgeSwitch />
        {session?.sessionId != null && (
          <button
            type="button"
            aria-label="Экспорт сессии"
            title={`Экспорт сессии (${isMac ? '⌘⇧E' : 'Ctrl+Shift+E'})`}
            onClick={() => exporter.getState().openCurrent()}
            className="grid size-8 place-items-center rounded-lg text-muted hover:bg-active hover:text-fg"
          >
            <FileDown size={16} aria-hidden="true" />
          </button>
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

      {status.state !== 'ready' ? (
        <div className="flex min-h-0 flex-1 items-center justify-center p-6">
          <ConnectionStatus status={status} />
        </div>
      ) : (
        <>
          <ChatView
            intro={
              session === null ? null : (
                <>
                  {project === undefined ? (
                    'Чат без проекта'
                  ) : (
                    <>
                      Проект <span className="font-mono text-fg-soft">{project.name}</span>
                    </>
                  )}
                  , модель{' '}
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
