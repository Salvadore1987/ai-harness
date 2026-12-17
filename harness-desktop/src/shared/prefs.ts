/**
 * Client-side settings, stored by main as JSON in `userData`. Nothing here is a secret: the API
 * key stays in the environment of the harness process.
 */

export interface Project {
  /** Absolute path of the folder; also the project's identity. */
  path: string;
  /** Display name, the last path segment. */
  name: string;
}

export interface Pin {
  sessionId: string;
  /** Project the session belongs to. */
  cwd: string;
}

export interface Layout {
  leftWidth: number;
  rightWidth: number;
  rightVisible: boolean;
}

export interface Prefs {
  version: 1;
  projects: Project[];
  activeProject: string | null;
  pinned: Pin[];
  /** Local session titles, sessionId → title; the harness keeps its own. */
  titles: Record<string, string>;
  layout: Layout;
}

export const LEFT_WIDTH = { min: 200, max: 420, initial: 264 } as const;
export const RIGHT_WIDTH = { min: 260, max: 560, initial: 340 } as const;

export function defaultPrefs(): Prefs {
  return {
    version: 1,
    projects: [],
    activeProject: null,
    pinned: [],
    titles: {},
    layout: {
      leftWidth: LEFT_WIDTH.initial,
      rightWidth: RIGHT_WIDTH.initial,
      rightVisible: true,
    },
  };
}

export function clampWidth(value: number, bounds: { min: number; max: number }): number {
  if (!Number.isFinite(value)) {
    return bounds.min;
  }
  return Math.round(Math.min(bounds.max, Math.max(bounds.min, value)));
}

/** Last segment of a path, for display. */
export function projectName(path: string): string {
  const trimmed = path.replace(/[\\/]+$/, '');
  const segments = trimmed.split(/[\\/]/);
  return segments[segments.length - 1] || trimmed || path;
}

/**
 * Reads settings of unknown shape (a file from disk or a message from the renderer): keeps what is
 * well-formed, drops the rest, fills the gaps with defaults.
 */
export function normalizePrefs(raw: unknown): Prefs {
  const prefs = defaultPrefs();
  if (!isRecord(raw)) {
    return prefs;
  }

  const seen = new Set<string>();
  for (const item of asArray(raw['projects'])) {
    if (isRecord(item) && isNonEmptyString(item['path']) && !seen.has(item['path'])) {
      seen.add(item['path']);
      const name = isNonEmptyString(item['name']) ? item['name'] : projectName(item['path']);
      prefs.projects.push({ path: item['path'], name });
    }
  }

  const active = raw['activeProject'];
  prefs.activeProject = typeof active === 'string' && seen.has(active) ? active : null;

  const pinned = new Set<string>();
  for (const item of asArray(raw['pinned'])) {
    if (
      isRecord(item) &&
      isNonEmptyString(item['sessionId']) &&
      isNonEmptyString(item['cwd']) &&
      !pinned.has(item['sessionId'])
    ) {
      pinned.add(item['sessionId']);
      prefs.pinned.push({ sessionId: item['sessionId'], cwd: item['cwd'] });
    }
  }

  if (isRecord(raw['titles'])) {
    for (const [sessionId, title] of Object.entries(raw['titles'])) {
      if (typeof title === 'string' && title.trim() !== '') {
        prefs.titles[sessionId] = title.trim();
      }
    }
  }

  const layout = raw['layout'];
  if (isRecord(layout)) {
    if (typeof layout['leftWidth'] === 'number') {
      prefs.layout.leftWidth = clampWidth(layout['leftWidth'], LEFT_WIDTH);
    }
    if (typeof layout['rightWidth'] === 'number') {
      prefs.layout.rightWidth = clampWidth(layout['rightWidth'], RIGHT_WIDTH);
    }
    if (typeof layout['rightVisible'] === 'boolean') {
      prefs.layout.rightVisible = layout['rightVisible'];
    }
  }
  return prefs;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function isNonEmptyString(value: unknown): value is string {
  return typeof value === 'string' && value !== '';
}

function asArray(value: unknown): unknown[] {
  return Array.isArray(value) ? value : [];
}
