import { PanelRight } from 'lucide-react';
import { useConnection } from '../store/connection';
import { useSessionOutputs } from '../hooks/useSessionOutputs';
import { panel, usePanel, useWorkspace, workspace } from '../store';
import type { PanelTab } from '../store/panel';
import { isChatSession } from '../store/workspace';
import { ContextSection } from './panel/ContextSection';
import { FilePreviewPane } from './panel/FilePreviewPane';
import { OutputsSection } from './panel/OutputsSection';
import { ToolsSection } from './panel/ToolsSection';

const TABS: readonly { id: PanelTab; label: string }[] = [
  { id: 'files', label: 'Файлы' },
  { id: 'context', label: 'Контекст' },
  { id: 'tools', label: 'Инструменты' },
];

/**
 * Right column: files of the session with a preview, the context and the tools. A chat has only
 * the context: files and tools belong to project sessions.
 */
export function RightPanel() {
  const ready = useConnection((state) => state.status.state === 'ready');
  const session = useWorkspace((state) => state.session);
  const inChat = useWorkspace(isChatSession);
  const preview = usePanel((state) => state.preview);
  const tab = usePanel((state) => state.tab);
  const outputs = useSessionOutputs();

  if (!ready || session === null) {
    return (
      <aside
        aria-label="Панель сессии"
        className="flex h-full min-w-0 flex-col items-center justify-center gap-2 p-6 text-center text-[13px] text-muted"
      >
        <p>Здесь появятся файлы, которые создаст агент, контекст сессии и инструменты.</p>
        <p>Начните чат или сессию проекта.</p>
      </aside>
    );
  }

  const shown = inChat ? 'context' : tab;
  return (
    <aside aria-label="Панель сессии" className="flex h-full min-w-0 flex-col">
      <header className="app-drag flex h-12 flex-none items-center gap-2 border-b border-border px-2">
        {inChat ? (
          <h2 className="flex-1 px-2 font-semibold">Контекст</h2>
        ) : (
          <div role="tablist" aria-label="Разделы панели" className="flex min-w-0 flex-1 gap-0.5">
            {TABS.map(({ id, label }) => (
              <button
                key={id}
                type="button"
                role="tab"
                id={`panel-tab-${id}`}
                aria-selected={shown === id}
                aria-controls="panel-body"
                onClick={() => panel.getState().setTab(id)}
                className={`h-8 min-w-0 truncate rounded-lg px-2 text-[13px] ${
                  shown === id ? 'bg-active text-fg' : 'text-subtle hover:bg-hover hover:text-fg'
                }`}
              >
                {label}
                {id === 'files' && outputs.length > 0 && ` ${String(outputs.length)}`}
              </button>
            ))}
          </div>
        )}
        <button
          type="button"
          aria-label="Скрыть панель"
          title="Скрыть панель (⌘B)"
          onClick={() => workspace.getState().toggleRightPanel()}
          className="grid size-8 flex-none place-items-center rounded-lg text-fg-soft hover:bg-active hover:text-fg"
        >
          <PanelRight size={18} aria-hidden="true" />
        </button>
      </header>
      <div
        id="panel-body"
        role={inChat ? undefined : 'tabpanel'}
        aria-labelledby={inChat ? undefined : `panel-tab-${shown}`}
        className="flex min-h-0 flex-1 flex-col"
      >
        {shown === 'files' && preview !== null ? (
          <FilePreviewPane
            preview={preview}
            output={outputs.find((item) => item.path === preview.path) ?? null}
          />
        ) : (
          <div className="thin-scroll flex min-h-0 flex-1 flex-col gap-4.5 overflow-y-auto px-4 py-5">
            {shown === 'files' && <OutputsSection outputs={outputs} />}
            {shown === 'context' && <ContextSection inChat={inChat} />}
            {shown === 'tools' && <ToolsSection mode={session.mode} />}
            {inChat && (
              <p role="note" className="px-3.5 text-xs text-muted">
                Папка проекта и инструменты доступны в сессиях проекта.
              </p>
            )}
          </div>
        )}
      </div>
    </aside>
  );
}
