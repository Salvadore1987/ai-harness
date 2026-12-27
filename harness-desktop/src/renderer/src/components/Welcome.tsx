import { Folder, SquarePen, Workflow } from 'lucide-react';
import { useMemo, type ReactNode } from 'react';
import type { InitializeResult } from '@shared/protocol';
import { shortModelName } from '../lib/models';
import { recentSessions, sidebarSessions } from '../lib/sessions';
import { relativeTime } from '../lib/time';
import { useWorkspace, workflows, workspace } from '../store';
import { HarnessMark } from './HarnessMark';

const isMac = navigator.userAgent.includes('Macintosh');
const MOD = isMac ? '⌘' : 'Ctrl+';

/** What the app shows before a session is open: where to start and the latest sessions. */
export function Welcome({ info }: { info: InitializeResult }) {
  const prefs = useWorkspace((state) => state.prefs);
  const sessionsByCwd = useWorkspace((state) => state.sessionsByCwd);
  const chatsDirectory = useWorkspace((state) => state.chatsDirectory);
  const providers = useWorkspace((state) => state.providers);
  const actions = workspace.getState();

  const recent = useMemo(
    () =>
      recentSessions(
        sidebarSessions(sessionsByCwd, prefs.pinned, prefs.titles, chatsDirectory, prefs.projects),
      ),
    [sessionsByCwd, prefs.pinned, prefs.titles, chatsDirectory, prefs.projects],
  );
  const name = providers.find((item) => item.active)?.provider ?? info.state.provider;
  const provider = providers.find((item) => item.provider === name);
  const model = provider?.defaultModel ?? info.state.model;
  const project = prefs.activeProject ?? prefs.projects[0]?.path ?? null;

  return (
    <div className="thin-scroll flex min-h-0 flex-1 flex-col items-center justify-center-safe gap-9 overflow-y-auto px-12 py-8 [@media(max-height:700px)]:gap-6">
      <div className="flex flex-col items-center gap-3.5 text-center">
        <HarnessMark size={48} />
        <h1 className="text-[26px] font-semibold">Добро пожаловать в Harness</h1>
        <p className="max-w-md leading-relaxed text-subtle">
          Агент работает с моделью{' '}
          <span className="font-mono text-fg-soft" title={model}>
            {shortModelName(model)}
          </span>{' '}
          через {provider?.displayName ?? name}. Выберите, с чего начать.
        </p>
      </div>

      <div className="grid w-full max-w-[720px] grid-cols-3 gap-3">
        <StartCard
          icon={<SquarePen size={20} />}
          title="Новый чат"
          shortcut={`${MOD}N`}
          text="Разговор без проекта: вопросы, тексты, разбор идей."
          onClick={() => void actions.newChat()}
        />
        <StartCard
          icon={<Folder size={20} />}
          title="Сессия в проекте"
          text="Агент читает и меняет файлы папки проекта."
          onClick={() =>
            void (project === null ? actions.addProject() : actions.newProjectSession(project))
          }
        />
        <StartCard
          icon={<Workflow size={20} />}
          title="Сценарии"
          text="Граф из нескольких агентов на одной задаче."
          onClick={() => void workflows.getState().show()}
        />
      </div>

      {recent.length > 0 && (
        <section
          aria-labelledby="welcome-recent"
          className="flex w-full max-w-[720px] flex-col gap-1"
        >
          <h2 id="welcome-recent" className="mb-1 px-1 text-xs font-normal text-muted">
            Продолжить
          </h2>
          {recent.map((session) => (
            <button
              key={`${session.cwd}\n${session.sessionId}`}
              type="button"
              onClick={() => void actions.resumeSession(session.sessionId, session.cwd)}
              className="flex items-center gap-3 rounded-lg px-3 py-2 text-left text-fg-soft hover:bg-hover"
            >
              <span className="min-w-0 flex-1 truncate">{session.title}</span>
              <span className="rounded-md bg-active px-2 py-0.5 text-xs text-subtle">
                {session.project ?? 'чат'}
              </span>
              <span className="w-24 flex-none text-right text-xs text-muted">
                {relativeTime(session.createdAt)}
              </span>
            </button>
          ))}
        </section>
      )}

      <p className="text-xs text-muted">{MOD}K — поиск и команды</p>
    </div>
  );
}

interface StartCardProps {
  icon: ReactNode;
  title: string;
  shortcut?: string;
  text: string;
  onClick: () => void;
}

function StartCard({ icon, title, shortcut, text, onClick }: StartCardProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="flex flex-col items-start gap-2.5 rounded-xl border border-border bg-raised p-4 text-left hover:border-border-strong hover:bg-hover"
    >
      <span aria-hidden="true" className="text-accent">
        {icon}
      </span>
      <span className="flex w-full items-center">
        <b className="flex-1 font-semibold">{title}</b>
        {shortcut !== undefined && <kbd className="font-sans text-xs text-muted">{shortcut}</kbd>}
      </span>
      <span className="text-[13px] leading-snug text-muted">{text}</span>
    </button>
  );
}
