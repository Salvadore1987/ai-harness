import { PanelRightClose } from 'lucide-react';
import { useConnection } from '../store/connection';
import { useSessionOutputs } from '../hooks/useSessionOutputs';
import { usePanel, useWorkspace, workspace } from '../store';
import { isChatSession } from '../store/workspace';
import { ContextSection } from './panel/ContextSection';
import { FilePreviewPane } from './panel/FilePreviewPane';
import { OutputsSection } from './panel/OutputsSection';
import { ToolsSection } from './panel/ToolsSection';

/**
 * Right column: files of the session with a preview, the context and the tools. A chat has only
 * the context: files and tools belong to project sessions.
 */
export function RightPanel() {
  const ready = useConnection((state) => state.status.state === 'ready');
  const session = useWorkspace((state) => state.session);
  const inChat = useWorkspace(isChatSession);
  const preview = usePanel((state) => state.preview);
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

  return (
    <aside aria-label="Панель сессии" className="flex h-full min-w-0 flex-col">
      <header className="app-drag flex h-12 flex-none items-center justify-end border-b border-border px-2">
        <button
          type="button"
          aria-label="Скрыть панель"
          title="Скрыть панель (⌘B)"
          onClick={() => workspace.getState().toggleRightPanel()}
          className="grid size-8 place-items-center rounded-lg text-muted hover:bg-active hover:text-fg"
        >
          <PanelRightClose size={16} aria-hidden="true" />
        </button>
      </header>
      {inChat ? (
        <div className="thin-scroll flex min-h-0 flex-1 flex-col gap-6 overflow-y-auto px-3 py-4">
          <ContextSection />
          <p role="note" className="px-1 text-[13px] leading-relaxed text-muted">
            В чате модель только отвечает. Файлы, инструменты и режимы агента — в сессиях проектов:
            добавьте папку в разделе «Проекты».
          </p>
        </div>
      ) : preview !== null ? (
        <FilePreviewPane
          preview={preview}
          output={outputs.find((item) => item.path === preview.path) ?? null}
        />
      ) : (
        <div className="thin-scroll flex min-h-0 flex-1 flex-col gap-6 overflow-y-auto px-3 py-4">
          <OutputsSection outputs={outputs} />
          <ContextSection />
          <ToolsSection mode={session.mode} />
        </div>
      )}
    </aside>
  );
}

/** Title of a panel section. */
export function SectionTitle({ id, children }: { id: string; children: React.ReactNode }) {
  return (
    <h2 id={id} className="px-1 text-xs font-normal text-muted">
      {children}
    </h2>
  );
}
