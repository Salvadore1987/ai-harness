import { PanelLeft } from 'lucide-react';
import { useEffect } from 'react';
import { LEFT_WIDTH, RIGHT_WIDTH, type Layout } from '@shared/prefs';
import { AgentsScreen } from './components/agents/AgentsScreen';
import { CenterPane } from './components/CenterPane';
import { CommandPalette } from './components/CommandPalette';
import { ConfirmDialog } from './components/ConfirmDialog';
import { ExportDialog } from './components/ExportDialog';
import { ResizeHandle } from './components/ResizeHandle';
import { RightPanel } from './components/RightPanel';
import { SettingsDialog } from './components/SettingsDialog';
import { Sidebar } from './components/Sidebar';
import { useHotkeys } from './hooks/useHotkeys';
import { agents, useAgents, useWorkflows, useWorkspace, workflows, workspace } from './store';
import { unsavedAgent } from './store/agents';
import { unsaved } from './store/workflows';
import { WorkflowsScreen } from './components/workflows/WorkflowsScreen';
import { useConnection } from './store/connection';

const isMac = navigator.userAgent.includes('Macintosh');

/**
 * Three columns: sidebar, chat, right panel; side widths are dragged and remembered. The sidebar
 * may be hidden; the right panel shows only with a session.
 */
export function App() {
  const prefsLoaded = useWorkspace((state) => state.prefsLoaded);
  const layout = useWorkspace((state) => state.prefs.layout);
  const workflowsOpen = useWorkflows((state) => state.open);
  const agentsOpen = useAgents((state) => state.open);
  const hasSession = useWorkspace((state) => state.session !== null);
  useHotkeys();
  useHarnessConnection();
  useEffect(() => {
    const guard = (event: BeforeUnloadEvent): void => {
      if (unsaved(workflows.getState().editor) || unsavedAgent(agents.getState().editor)) {
        event.preventDefault();
      }
    };
    window.addEventListener('beforeunload', guard);
    return () => window.removeEventListener('beforeunload', guard);
  }, []);

  if (!prefsLoaded) {
    return null;
  }
  const setLayout = (patch: Partial<Layout>, persist: boolean) =>
    workspace.getState().setLayout(patch, persist);

  return (
    <div className="relative flex h-full">
      {layout.leftVisible && (
        <>
          <div style={{ width: layout.leftWidth }} className="h-full flex-none">
            <Sidebar />
          </div>
          <ResizeHandle
            side="left"
            label="Ширина боковой панели"
            width={layout.leftWidth}
            min={LEFT_WIDTH.min}
            max={LEFT_WIDTH.max}
            onResize={(leftWidth, persist) => setLayout({ leftWidth }, persist)}
          />
        </>
      )}
      <div className={`h-full min-w-0 flex-1 ${layout.leftVisible ? '' : 'sidebar-hidden'}`}>
        {workflowsOpen ? <WorkflowsScreen /> : agentsOpen ? <AgentsScreen /> : <CenterPane />}
      </div>
      {/* The panel shows the chat session; the other screens have none of it. */}
      {layout.rightVisible && !workflowsOpen && !agentsOpen && hasSession && (
        <>
          <ResizeHandle
            side="right"
            label="Ширина правой панели"
            width={layout.rightWidth}
            min={RIGHT_WIDTH.min}
            max={RIGHT_WIDTH.max}
            onResize={(rightWidth, persist) => setLayout({ rightWidth }, persist)}
          />
          <div style={{ width: layout.rightWidth }} className="h-full flex-none">
            <RightPanel />
          </div>
        </>
      )}
      {/* Next to the window buttons, in both states. After the headers: a later drag region would swallow its clicks. */}
      <button
        type="button"
        aria-label={layout.leftVisible ? 'Скрыть боковую панель' : 'Показать боковую панель'}
        title={`${layout.leftVisible ? 'Скрыть' : 'Показать'} панель (${isMac ? '⌘' : 'Ctrl+'}\\)`}
        aria-keyshortcuts={isMac ? 'Meta+\\' : 'Control+\\'}
        aria-expanded={layout.leftVisible}
        onClick={() => workspace.getState().toggleLeftPanel()}
        className="app-no-drag absolute top-2.5 left-[84px] z-20 grid size-7 place-items-center rounded-md text-muted hover:bg-active hover:text-fg"
      >
        <PanelLeft size={17} aria-hidden="true" />
      </button>
      <CommandPalette />
      <SettingsDialog />
      <ExportDialog />
      <ConfirmDialog />
    </div>
  );
}

/**
 * Loads the settings, then follows the harness process: a ready process (also after a restart)
 * reopens the active project, a lost one marks the workspace disconnected.
 */
function useHarnessConnection(): void {
  const connect = useConnection((state) => state.connect);

  useEffect(() => {
    let cancelled = false;
    let unsubscribe: (() => void) | undefined;
    let stopStatus: (() => void) | undefined;

    void workspace
      .getState()
      .loadPrefs()
      .then(() => {
        if (cancelled) {
          return;
        }
        let lastReady: unknown = null;
        unsubscribe = useConnection.subscribe((state) => {
          const status = state.status;
          if (status.state === 'ready') {
            if (status.info !== lastReady) {
              lastReady = status.info;
              void workspace.getState().onConnected(status.info);
            }
          } else {
            lastReady = null;
            workspace.getState().onDisconnected();
          }
        });
        stopStatus = connect();
      });

    const onFocus = () => void workspace.getState().refreshSessions();
    window.addEventListener('focus', onFocus);
    return () => {
      cancelled = true;
      unsubscribe?.();
      stopStatus?.();
      window.removeEventListener('focus', onFocus);
    };
  }, [connect]);
}
