import {
  ChevronRight,
  FileText,
  FolderMinus,
  Plus,
  Search,
  Settings,
  SquarePen,
  Workflow,
} from 'lucide-react';
import { useMemo, type ReactNode } from 'react';
import type { Project } from '@shared/prefs';
import {
  draftPlacement,
  sidebarSessions,
  type DraftPlacement,
  type SessionItem,
} from '../lib/sessions';
import { commands, exporter, useWorkflows, useWorkspace, workflows, workspace } from '../store';
import { RUN_TONE } from '../lib/workflows';
import { HarnessMark } from './HarnessMark';
import { ProviderStatus } from './ProviderStatus';
import { RowMenu } from './RowMenu';
import { SessionRow } from './SessionRow';

const isMac = navigator.userAgent.includes('Macintosh');
const MOD = isMac ? '⌘' : 'Ctrl+';

export function Sidebar() {
  const prefs = useWorkspace((state) => state.prefs);
  const sessionsByCwd = useWorkspace((state) => state.sessionsByCwd);
  const chatsDirectory = useWorkspace((state) => state.chatsDirectory);
  const current = useWorkspace((state) => state.session);
  const requestedDraft = useWorkspace((state) => state.requestedDraft);
  const connected = useWorkspace((state) => state.connected);
  const workflowsOpen = useWorkflows((state) => state.open);
  const liveRuns = useWorkflows((state) => state.live);
  const shownRun = useWorkflows((state) => (state.open ? state.run?.runId : undefined));
  const actions = workspace.getState();

  const groups = useMemo(
    () =>
      sidebarSessions(sessionsByCwd, prefs.pinned, prefs.titles, chatsDirectory, prefs.projects),
    [sessionsByCwd, prefs.pinned, prefs.titles, chatsDirectory, prefs.projects],
  );
  const draft =
    requestedDraft !== null && current?.sessionId === requestedDraft
      ? draftPlacement(current, sessionsByCwd, chatsDirectory, prefs.projects)
      : null;
  const chatDraft = draft?.project === null ? draft : null;

  const sessionRow = (item: SessionItem, showProject = false) => (
    <SessionRow
      key={item.sessionId}
      session={item}
      showProject={showProject}
      active={current?.sessionId === item.sessionId && current.cwd === item.cwd}
      onOpen={() => void actions.resumeSession(item.sessionId, item.cwd)}
      onTogglePin={() => actions.togglePin(item.sessionId, item.cwd)}
      onRename={(title) => actions.renameSession(item.sessionId, title)}
      onExport={() =>
        exporter.getState().open({ sessionId: item.sessionId, cwd: item.cwd, title: item.title })
      }
      onRemember={() => void commands.rememberSession(item.sessionId, item.cwd)}
      onAddToKnowledge={() => void commands.addSessionToKnowledge(item.sessionId)}
      onDelete={() => actions.requestDelete(item.sessionId, item.cwd)}
    />
  );

  return (
    <aside className="flex h-full min-h-0 flex-col bg-sidebar" aria-label="Чаты и проекты">
      <div className="app-drag flex items-center gap-2.5 px-4 pt-9 pb-2.5">
        <HarnessMark size={22} />
        <span className="text-[15px] font-semibold tracking-wide">Harness</span>
      </div>

      <nav className="flex flex-col gap-0.5 px-2 pt-1 pb-2" aria-label="Действия">
        <NavButton
          icon={<SquarePen size={16} />}
          label="Новый чат"
          shortcut={`${MOD}N`}
          disabled={!connected}
          onClick={() => void actions.newChat()}
        />
        <NavButton
          icon={<Search size={16} />}
          label="Поиск и команды"
          shortcut={`${MOD}K`}
          onClick={() => actions.setPaletteOpen(true)}
        />
        <NavButton
          icon={<Workflow size={16} />}
          label="Workflows"
          current={workflowsOpen}
          disabled={!connected}
          onClick={() =>
            workflowsOpen ? workflows.getState().hide() : void workflows.getState().show()
          }
        />
        {liveRuns.length > 0 && (
          <ul aria-label="Идущие запуски" className="flex flex-col gap-0.5">
            {liveRuns.map((run) => (
              <li key={run.runId}>
                <button
                  type="button"
                  aria-current={shownRun === run.runId ? 'page' : undefined}
                  title={`${run.workflowName} · ${run.project}: ${run.input}`}
                  onClick={() => void workflows.getState().showRun(run.runId)}
                  className={`flex w-full items-center gap-2 rounded-lg py-1.5 pr-2.5 pl-8 text-left text-[13px] hover:bg-hover ${
                    shownRun === run.runId ? 'bg-active' : ''
                  }`}
                >
                  <span
                    aria-hidden="true"
                    className={`size-1.5 flex-none rounded-full ${
                      run.status === 'waiting' ? 'bg-accent' : 'animate-pulse bg-ok'
                    }`}
                  />
                  <span className="min-w-0 flex-1 truncate">
                    {run.workflowName}
                    <span className="text-muted"> · {run.project}</span>
                  </span>
                  <span className={`flex-none text-xs ${RUN_TONE[run.status]}`}>
                    {run.status === 'waiting' ? 'ждёт решения' : 'идёт'}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </nav>

      <div className="thin-scroll flex min-h-0 flex-1 flex-col gap-[18px] overflow-y-auto px-2 pb-3">
        {groups.pinned.length > 0 && (
          <section className="flex flex-col gap-0.5" aria-labelledby="sidebar-pinned">
            <h2 id="sidebar-pinned" className="px-2.5 py-1 text-xs font-normal text-muted">
              Закреплённые
            </h2>
            {groups.pinned.map((item) => sessionRow(item, true))}
          </section>
        )}

        <section className="flex flex-col gap-0.5" aria-labelledby="sidebar-chats">
          <h2 id="sidebar-chats" className="px-2.5 py-1 text-xs font-normal text-muted">
            Чаты
          </h2>
          {chatDraft !== null && <DraftRow draft={chatDraft} />}
          {groups.chats.length === 0 && chatDraft === null ? (
            <p className="px-2.5 py-1 text-[13px] text-muted">Чатов пока нет</p>
          ) : (
            groups.chats.map((item) => sessionRow(item))
          )}
        </section>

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
              Добавьте папку проекта, чтобы агент работал с её файлами
            </button>
          )}
          {prefs.projects.map((project) => (
            <ProjectGroup
              key={project.path}
              project={project}
              expanded={prefs.expandedProjects.includes(project.path)}
              active={project.path === prefs.activeProject}
              connected={connected}
              sessions={groups.projects[project.path] ?? []}
              draft={draft?.project === project.path ? draft : null}
              hasPinned={groups.pinned.some((item) => item.cwd === project.path)}
              sessionRow={sessionRow}
            />
          ))}
        </section>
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

interface ProjectGroupProps {
  project: Project;
  expanded: boolean;
  /** The current session belongs to this project. */
  active: boolean;
  connected: boolean;
  /** Sessions of the project that are not pinned. */
  sessions: SessionItem[];
  /** The open session of this project before its first message. */
  draft: DraftPlacement | null;
  hasPinned: boolean;
  sessionRow: (item: SessionItem) => ReactNode;
}

/** A project row that expands into its sessions; `+` starts a session of the project. */
function ProjectGroup({
  project,
  expanded,
  active,
  connected,
  sessions,
  draft,
  hasPinned,
  sessionRow,
}: ProjectGroupProps) {
  const actions = workspace.getState();
  const listId = `project-sessions-${encodeURIComponent(project.path)}`;
  return (
    <div className="flex flex-col gap-0.5">
      <div
        className={`group flex min-h-8 items-center gap-1.5 rounded-lg pr-1.5 pl-1.5 ${
          active ? 'text-fg' : 'text-fg-soft'
        } hover:bg-hover`}
      >
        <button
          type="button"
          title={project.path}
          aria-expanded={expanded}
          aria-controls={listId}
          onClick={() => void actions.toggleProject(project.path)}
          className="flex min-w-0 flex-1 items-center gap-1.5 py-1.5 text-left"
        >
          <ChevronRight
            size={14}
            aria-hidden="true"
            className={`flex-none text-subtle transition-transform ${expanded ? 'rotate-90' : ''}`}
          />
          <span className={`truncate ${active ? 'font-medium' : ''}`}>{project.name}</span>
        </button>
        <button
          type="button"
          aria-label={`Новая сессия в ${project.name}`}
          title={`Новая сессия в ${project.name}`}
          disabled={!connected}
          onClick={() => void actions.newProjectSession(project.path)}
          className="grid size-6 flex-none place-items-center rounded-md text-muted opacity-0 group-focus-within:opacity-100 group-hover:opacity-100 hover:bg-active hover:text-fg focus-visible:opacity-100 disabled:hidden"
        >
          <Plus size={14} aria-hidden="true" />
        </button>
        <RowMenu
          label={`Действия с проектом ${project.name}`}
          items={[
            ...(connected
              ? [
                  {
                    label: 'Инициализировать (INIT.md)',
                    icon: <FileText size={14} />,
                    onSelect: () => void commands.initProject(project.path),
                  },
                ]
              : []),
            {
              label: 'Убрать из списка',
              icon: <FolderMinus size={14} />,
              onSelect: () => void actions.removeProject(project.path),
            },
          ]}
        />
      </div>
      {expanded && (
        <div
          id={listId}
          role="group"
          aria-label={`Сессии ${project.name}`}
          className="ml-3 flex flex-col gap-0.5 border-l border-border pl-1.5"
        >
          {draft !== null && <DraftRow draft={draft} />}
          {sessions.length === 0 && draft === null ? (
            <p className="px-2.5 py-1 text-[13px] text-muted">
              {hasPinned ? 'Остальные сессии закреплены' : 'Сессий пока нет'}
            </p>
          ) : (
            sessions.map((item) => sessionRow(item))
          )}
        </div>
      )}
    </div>
  );
}

/** The open session that the harness has not stored yet; it becomes a real row after a reply. */
function DraftRow({ draft }: { draft: DraftPlacement }) {
  return (
    <div
      aria-current="true"
      className="flex min-h-8 items-center gap-2.5 rounded-lg bg-active pr-1.5 pl-2.5 text-fg"
    >
      <SquarePen size={14} aria-hidden="true" className="flex-none text-subtle" />
      <span className="truncate py-1.5">{draft.title}</span>
    </div>
  );
}

interface NavButtonProps {
  icon: ReactNode;
  label: string;
  shortcut?: string;
  disabled?: boolean;
  /** The screen of this item is open. */
  current?: boolean;
  onClick: () => void;
}

function NavButton({
  icon,
  label,
  shortcut,
  disabled = false,
  current = false,
  onClick,
}: NavButtonProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-keyshortcuts={shortcut?.replace('⌘', 'Meta+').replace('Ctrl+', 'Control+')}
      aria-current={current ? 'page' : undefined}
      className={`flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-left text-fg-soft hover:bg-hover disabled:opacity-50 disabled:hover:bg-transparent ${
        current ? 'bg-active' : ''
      }`}
    >
      <span aria-hidden="true">{icon}</span>
      <span className="flex-1">{label}</span>
      {shortcut !== undefined && <kbd className="font-sans text-xs text-muted">{shortcut}</kbd>}
    </button>
  );
}
