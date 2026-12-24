import type { Pin, Prefs, Project } from '@shared/prefs';
import type { SessionSummary } from '@shared/protocol';

export interface SessionItem {
  sessionId: string;
  /** Local title if the user renamed the session, otherwise the harness title. */
  title: string;
  provider: SessionSummary['provider'];
  createdAt: string;
  pinned: boolean;
  /** Folder of the session: a project or the chats folder. */
  cwd: string;
  /** Name of the session's project; `null` for a chat. */
  project: string | null;
}

export interface SidebarSessions {
  /** Pinned chats and project sessions, newest first. */
  pinned: SessionItem[];
  /** Chats that are not pinned, in the harness order (newest first). */
  chats: SessionItem[];
  /** Sessions of each listed project that are not pinned, by project path. */
  projects: Record<string, SessionItem[]>;
}

/** Stored sessions by their folder, as `session.list` returned them. */
export type SessionsByCwd = Readonly<Record<string, readonly SessionSummary[]>>;

const UNTITLED = 'Без названия';

/**
 * Splits the listed sessions into the sidebar's sections: a pinned session moves to «Закреплённые»
 * and is not repeated in its chat or project list. Folders that are neither the chats folder nor
 * a project are left out.
 */
export function sidebarSessions(
  sessionsByCwd: SessionsByCwd,
  pins: readonly Pin[],
  titles: Readonly<Record<string, string>>,
  chatsDirectory: string | null,
  projects: readonly Project[],
): SidebarSessions {
  const pinnedIds = new Set(pins.map((pin) => `${pin.cwd}\n${pin.sessionId}`));
  const items = (cwd: string, project: string | null): SessionItem[] =>
    (sessionsByCwd[cwd] ?? []).map((session) => ({
      sessionId: session.sessionId,
      title: titles[session.sessionId] ?? (session.title.trim() || UNTITLED),
      provider: session.provider,
      createdAt: session.createdAt,
      pinned: pinnedIds.has(`${cwd}\n${session.sessionId}`),
      cwd,
      project,
    }));

  const pinned: SessionItem[] = [];
  const unpinned = (list: SessionItem[]): SessionItem[] => {
    pinned.push(...list.filter((item) => item.pinned));
    return list.filter((item) => !item.pinned);
  };

  const chats = chatsDirectory === null ? [] : unpinned(items(chatsDirectory, null));
  const byProject: Record<string, SessionItem[]> = {};
  for (const project of projects) {
    if (project.path !== chatsDirectory) {
      byProject[project.path] = unpinned(items(project.path, project.name));
    }
  }
  pinned.sort((a, b) => b.createdAt.localeCompare(a.createdAt));
  return { pinned, chats, projects: byProject };
}

/**
 * Folders whose sessions the workspace lists: the chats, the current context, the expanded
 * projects and the projects with pinned sessions. Each once, chats first.
 */
export function listedDirectories(prefs: Prefs, chatsDirectory: string | null): string[] {
  const known = new Set(prefs.projects.map((project) => project.path));
  const folders = [
    chatsDirectory,
    prefs.activeProject,
    ...prefs.expandedProjects,
    ...prefs.pinned.map((pin) => pin.cwd).filter((cwd) => known.has(cwd)),
  ];
  return [...new Set(folders.filter((folder): folder is string => folder !== null))];
}

/** Pins without the sessions that no longer exist in the folder's list. */
export function prunePins(
  pins: readonly Pin[],
  cwd: string,
  sessions: readonly SessionSummary[],
): Pin[] {
  const existing = new Set(sessions.map((session) => session.sessionId));
  return pins.filter((pin) => pin.cwd !== cwd || existing.has(pin.sessionId));
}

/** Where the sidebar shows the open session that is not stored yet. */
export interface DraftPlacement {
  /** Project path; `null` — the «Чаты» section. */
  project: string | null;
  title: string;
}

/**
 * The open session before its first message: the harness stores it only then, so the sidebar
 * shows it as a draft row — «Новый чат» among the chats or «Новая сессия» in its project.
 * `null` when the session is already in its folder's list or the folder is neither the chats nor
 * a project.
 */
export function draftPlacement(
  session: { sessionId: string | null; cwd: string } | null,
  sessionsByCwd: SessionsByCwd,
  chatsDirectory: string | null,
  projects: readonly Project[],
): DraftPlacement | null {
  if (session === null) {
    return null;
  }
  const stored = sessionsByCwd[session.cwd]?.some((item) => item.sessionId === session.sessionId);
  if (stored === true) {
    return null;
  }
  if (session.cwd === chatsDirectory) {
    return { project: null, title: 'Новый чат' };
  }
  return projects.some((project) => project.path === session.cwd)
    ? { project: session.cwd, title: 'Новая сессия' }
    : null;
}

/** The newest sessions of every group, for the welcome screen. */
export function recentSessions(groups: SidebarSessions, limit = 3): SessionItem[] {
  return [...groups.pinned, ...groups.chats, ...Object.values(groups.projects).flat()]
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
    .slice(0, limit);
}
