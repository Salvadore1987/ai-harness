import type { Pin } from '@shared/prefs';
import type { SessionSummary } from '@shared/protocol';

export interface SessionItem {
  sessionId: string;
  /** Local title if the user renamed the session, otherwise the harness title. */
  title: string;
  provider: SessionSummary['provider'];
  createdAt: string;
  pinned: boolean;
}

export interface SidebarSessions {
  pinned: SessionItem[];
  recents: SessionItem[];
}

const UNTITLED = 'Без названия';

/**
 * Splits the sessions of the active project into pinned and recent ones; a pinned session is not
 * repeated in recents. Order is the harness order, newest first.
 */
export function sidebarSessions(
  sessions: readonly SessionSummary[],
  pins: readonly Pin[],
  titles: Readonly<Record<string, string>>,
  cwd: string | null,
): SidebarSessions {
  const pinnedIds = new Set(pins.filter((pin) => pin.cwd === cwd).map((pin) => pin.sessionId));
  const items = sessions.map((session): SessionItem => ({
    sessionId: session.sessionId,
    title: titles[session.sessionId] ?? (session.title.trim() || UNTITLED),
    provider: session.provider,
    createdAt: session.createdAt,
    pinned: pinnedIds.has(session.sessionId),
  }));
  return {
    pinned: items.filter((item) => item.pinned),
    recents: items.filter((item) => !item.pinned),
  };
}

/** Pins without the sessions that no longer exist in the project's list. */
export function prunePins(
  pins: readonly Pin[],
  cwd: string,
  sessions: readonly SessionSummary[],
): Pin[] {
  const existing = new Set(sessions.map((session) => session.sessionId));
  return pins.filter((pin) => pin.cwd !== cwd || existing.has(pin.sessionId));
}
