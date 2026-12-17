import { Folder, FolderMinus, Plus, Search, Settings } from 'lucide-react';
import { useMemo, type ReactNode } from 'react';
import { sidebarSessions } from '../lib/sessions';
import { useWorkspace, workspace } from '../store';
import { ProviderStatus } from './ProviderStatus';
import { RowMenu } from './RowMenu';
import { SessionRow } from './SessionRow';
import { HarnessMark } from './HarnessMark';

const isMac = navigator.userAgent.includes('Macintosh');
const MOD = isMac ? '⌘' : 'Ctrl+';

export function Sidebar() {
  const prefs = useWorkspace((state) => state.prefs);
  const sessions = useWorkspace((state) => state.sessions);
  const current = useWorkspace((state) => state.session);
  const connected = useWorkspace((state) => state.connected);
  const actions = workspace.getState();

  const { pinned, recents } = useMemo(
    () => sidebarSessions(sessions, prefs.pinned, prefs.titles, prefs.activeProject),
    [sessions, prefs.pinned, prefs.titles, prefs.activeProject],
  );

  const sessionRow = (item: (typeof recents)[number]) => (
    <SessionRow
      key={item.sessionId}
      session={item}
      active={current?.sessionId === item.sessionId}
      onOpen={() => void actions.resumeSession(item.sessionId)}
      onTogglePin={() => actions.togglePin(item.sessionId)}
      onRename={(title) => actions.renameSession(item.sessionId, title)}
      onDelete={() => actions.requestDelete(item.sessionId)}
    />
  );

  return (
    <aside className="flex h-full min-h-0 flex-col bg-sidebar" aria-label="Проекты и сессии">
      <div className="app-drag flex items-center gap-2.5 px-4 pt-9 pb-2.5">
        <HarnessMark size={22} />
        <span className="text-[15px] font-semibold tracking-wide">Harness</span>
      </div>

      <nav className="flex flex-col gap-0.5 px-2 pt-1 pb-2" aria-label="Действия">
        <NavButton
          icon={<Plus size={16} />}
          label="Новая сессия"
          shortcut={`${MOD}N`}
          disabled={!connected && prefs.activeProject !== null}
          onClick={() => void actions.newSession()}
        />
        <NavButton
          icon={<Search size={16} />}
          label="Поиск и команды"
          shortcut={`${MOD}K`}
          onClick={() => actions.setPaletteOpen(true)}
        />
      </nav>

      <div className="thin-scroll flex min-h-0 flex-1 flex-col gap-[18px] overflow-y-auto px-2 pb-3">
        <section className="flex flex-col gap-0.5" aria-labelledby="sidebar-projects">
          <div className="flex items-center justify-between px-2.5 py-1 text-xs text-muted">
            <h2 id="sidebar-projects" className="font-normal">
              Проекты
            </h2>
            <button
              type="button"
              aria-label="Добавить папку проекта"
              title="Добавить папку проекта"
              onClick={() => void actions.addProject()}
              className="grid size-6 place-items-center rounded-md text-muted hover:bg-active hover:text-fg"
            >
              <Plus size={14} aria-hidden="true" />
            </button>
          </div>
          {prefs.projects.length === 0 && (
            <button
              type="button"
              onClick={() => void actions.addProject()}
              className="mx-1 rounded-lg border border-dashed border-border-strong px-3 py-2.5 text-left text-[13px] text-subtle hover:border-muted hover:text-fg"
            >
              Добавьте папку проекта, чтобы начать
            </button>
          )}
          {prefs.projects.map((project) => {
            const active = project.path === prefs.activeProject;
            return (
              <div
                key={project.path}
                className={`group flex min-h-8 items-center gap-2.5 rounded-lg pr-1.5 pl-2.5 ${
                  active ? 'bg-active text-fg' : 'text-fg-soft hover:bg-hover'
                }`}
              >
                <Folder size={16} aria-hidden="true" className="flex-none text-subtle" />
                <button
                  type="button"
                  title={project.path}
                  aria-current={active ? 'true' : undefined}
                  onClick={() => void actions.selectProject(project.path)}
                  className="min-w-0 flex-1 truncate py-1.5 text-left"
                >
                  {project.name}
                </button>
                <RowMenu
                  label={`Действия с проектом ${project.name}`}
                  items={[
                    {
                      label: 'Убрать из списка',
                      icon: <FolderMinus size={14} />,
                      onSelect: () => void actions.removeProject(project.path),
                    },
                  ]}
                />
              </div>
            );
          })}
        </section>

        {pinned.length > 0 && (
          <section className="flex flex-col gap-0.5" aria-labelledby="sidebar-pinned">
            <h2 id="sidebar-pinned" className="px-2.5 py-1 text-xs font-normal text-muted">
              Закреплённые
            </h2>
            {pinned.map(sessionRow)}
          </section>
        )}

        {prefs.activeProject !== null && (
          <section className="flex flex-col gap-0.5" aria-labelledby="sidebar-recents">
            <h2 id="sidebar-recents" className="px-2.5 py-1 text-xs font-normal text-muted">
              Недавние
            </h2>
            {recents.length === 0 ? (
              <p className="px-2.5 py-1 text-[13px] text-muted">
                {pinned.length === 0 ? 'Сессий пока нет' : 'Остальные сессии закреплены'}
              </p>
            ) : (
              recents.map(sessionRow)
            )}
          </section>
        )}
      </div>

      <div className="flex items-center gap-2.5 border-t border-border px-3 py-2.5">
        <ProviderStatus />
        <button
          type="button"
          aria-label="Настройки"
          title={`Настройки (${MOD},)`}
          aria-keyshortcuts={isMac ? 'Meta+,' : 'Control+,'}
          onClick={() => actions.setSettingsOpen(true)}
          className="grid size-8 flex-none place-items-center rounded-lg text-subtle enabled:hover:bg-active enabled:hover:text-fg disabled:opacity-50"
        >
          <Settings size={17} aria-hidden="true" />
        </button>
      </div>
    </aside>
  );
}

interface NavButtonProps {
  icon: ReactNode;
  label: string;
  shortcut: string;
  disabled?: boolean;
  onClick: () => void;
}

function NavButton({ icon, label, shortcut, disabled = false, onClick }: NavButtonProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-keyshortcuts={shortcut.replace('⌘', 'Meta+').replace('Ctrl+', 'Control+')}
      className="flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-left text-fg-soft hover:bg-hover disabled:opacity-50 disabled:hover:bg-transparent"
    >
      <span aria-hidden="true">{icon}</span>
      <span className="flex-1">{label}</span>
      <kbd className="font-sans text-xs text-muted">{shortcut}</kbd>
    </button>
  );
}
