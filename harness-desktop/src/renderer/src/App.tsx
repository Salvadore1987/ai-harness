import { useEffect } from 'react';
import { LEFT_WIDTH, RIGHT_WIDTH, type Layout } from '@shared/prefs';
import { CenterPane } from './components/CenterPane';
import { CommandPalette } from './components/CommandPalette';
import { ConfirmDialog } from './components/ConfirmDialog';
import { ExportDialog } from './components/ExportDialog';
import { ResizeHandle } from './components/ResizeHandle';
import { RightPanel } from './components/RightPanel';
import { SettingsDialog } from './components/SettingsDialog';
import { Sidebar } from './components/Sidebar';
import { useHotkeys } from './hooks/useHotkeys';
import { useWorkflows, useWorkspace, workflows, workspace } from './store';
import { unsaved } from './store/workflows';
import { WorkflowsScreen } from './components/workflows/WorkflowsScreen';
import { useConnection } from './store/connection';

/** Three columns: sidebar, chat, right panel; side widths are dragged and remembered. */
export function App() {
  const prefsLoaded = useWorkspace((state) => state.prefsLoaded);
  const layout = useWorkspace((state) => state.prefs.layout);
  const workflowsOpen = useWorkflows((state) => state.open);
  useHotkeys();
  useHarnessConnection();
  useEffect(() => {
    const guard = (event: BeforeUnloadEvent): void => {
      if (unsaved(workflows.getState().editor)) {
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
    <div className="flex h-full">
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
      <div className="h-full min-w-0 flex-1">
        {workflowsOpen ? <WorkflowsScreen /> : <CenterPane />}
      </div>
      {/* The panel shows the chat session; Workflows has its own node panel. */}
      {layout.rightVisible && !workflowsOpen && (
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
