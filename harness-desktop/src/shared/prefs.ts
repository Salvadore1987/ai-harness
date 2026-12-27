import type { Provider } from './protocol';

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
  /** Project the session belongs to, or the chats folder for a chat. */
  cwd: string;
}

export interface Layout {
  leftWidth: number;
  rightWidth: number;
  rightVisible: boolean;
  /** The sidebar with the chats and projects is shown. */
  leftVisible: boolean;
}

/** What the settings window edits. */
export interface Settings {
  /** Absolute path of the harness binary; `null` — `HARNESS_BIN` or the bundled one. */
  harnessBinary: string | null;
  /** Provider of every new session; `null` — the harness default. */
  startupProvider: Provider | null;
  /** Model of every new session, of `startupProvider`; `null` — the provider's default. */
  defaultModel: string | null;
  /** Show the model's thinking in the chat. */
  showThinking: boolean;
  /** New sessions start agents the model chose without a question (`session.start`). */
  agentAutostart: boolean;
  /** Agents that work at the same time, for the whole harness (`agent.parallel.set`). */
  agentParallel: number;
  /** Only the dark theme so far: the light one is out of scope. */
  theme: 'dark';
}

export interface Prefs {
  version: 1;
  projects: Project[];
  /** Context of the current session: a project's path, or `null` for the chats. */
  activeProject: string | null;
  /** Projects open in the sidebar with their sessions listed; only paths from `projects`. */
  expandedProjects: string[];
  pinned: Pin[];
  /** Local session titles, sessionId → title; the harness keeps its own. */
  titles: Record<string, string>;
  layout: Layout;
  settings: Settings;
  /**
   * Global memory switch: whether new sessions see the long-term memory (`session.start
   * {memory}`). The open session has its own switch (`memory.toggle`).
   */
  memoryEnabled: boolean;
  /** The same for the knowledge base (`session.start {knowledge}`, `knowledge.toggle`). */
  knowledgeEnabled: boolean;
  /** The sidebar hides its list of workflows under the Workflows button. */
  workflowsCollapsed: boolean;
  /** The same for its list of agents under the Agents button. */
  agentsCollapsed: boolean;
}

export const LEFT_WIDTH = { min: 200, max: 420, initial: 264 } as const;
export const RIGHT_WIDTH = { min: 310, max: 560, initial: 340 } as const;

/** Limits the harness accepts, and its default. */
export const AGENT_PARALLEL = { min: 1, max: 16, initial: 4 } as const;

export function defaultPrefs(): Prefs {
  return {
    version: 1,
    projects: [],
    activeProject: null,
    expandedProjects: [],
    pinned: [],
    titles: {},
    layout: {
      leftWidth: LEFT_WIDTH.initial,
      rightWidth: RIGHT_WIDTH.initial,
      rightVisible: true,
      leftVisible: true,
    },
    settings: defaultSettings(),
    memoryEnabled: true,
    knowledgeEnabled: true,
    workflowsCollapsed: false,
    agentsCollapsed: false,
  };
}

export function defaultSettings(): Settings {
  return {
    harnessBinary: null,
    startupProvider: null,
    defaultModel: null,
    showThinking: true,
    agentAutostart: false,
    agentParallel: AGENT_PARALLEL.initial,
    theme: 'dark',
  };
}

/** Provider id as the harness accepts it; the harness reports whether it exists. */
const PROVIDER_ID = /^[a-z0-9][a-z0-9-]{0,31}$/;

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

  // Settings written before the field existed: the active project stays open.
  const expanded = raw['expandedProjects'];
  if (Array.isArray(expanded)) {
    const open = new Set<string>();
    for (const item of expanded) {
      if (typeof item === 'string' && seen.has(item) && !open.has(item)) {
        open.add(item);
        prefs.expandedProjects.push(item);
      }
    }
  } else if (prefs.activeProject !== null) {
    prefs.expandedProjects.push(prefs.activeProject);
  }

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
    if (typeof layout['leftVisible'] === 'boolean') {
      prefs.layout.leftVisible = layout['leftVisible'];
    }
  }
  prefs.settings = normalizeSettings(raw['settings']);
  // Settings written before a switch existed keep it on.
  if (typeof raw['memoryEnabled'] === 'boolean') {
    prefs.memoryEnabled = raw['memoryEnabled'];
  }
  if (typeof raw['knowledgeEnabled'] === 'boolean') {
    prefs.knowledgeEnabled = raw['knowledgeEnabled'];
  }
  prefs.workflowsCollapsed = raw['workflowsCollapsed'] === true;
  prefs.agentsCollapsed = raw['agentsCollapsed'] === true;
  return prefs;
}

/** Settings of unknown shape: a relative binary path or an unknown provider fall back to defaults. */
export function normalizeSettings(raw: unknown): Settings {
  const settings = defaultSettings();
  if (!isRecord(raw)) {
    return settings;
  }
  const binary = raw['harnessBinary'];
  if (typeof binary === 'string' && /^(\/|[A-Za-z]:[\\/])/.test(binary.trim())) {
    settings.harnessBinary = binary.trim();
  }
  const provider = raw['startupProvider'];
  settings.startupProvider =
    typeof provider === 'string' && PROVIDER_ID.test(provider) ? provider : null;
  const model = raw['defaultModel'];
  settings.defaultModel =
    settings.startupProvider !== null && typeof model === 'string' && model.trim() !== ''
      ? model.trim()
      : null;
  if (typeof raw['showThinking'] === 'boolean') {
    settings.showThinking = raw['showThinking'];
  }
  settings.agentAutostart = raw['agentAutostart'] === true;
  const parallel = raw['agentParallel'];
  if (
    typeof parallel === 'number' &&
    Number.isInteger(parallel) &&
    parallel >= AGENT_PARALLEL.min &&
    parallel <= AGENT_PARALLEL.max
  ) {
    settings.agentParallel = parallel;
  }
  return settings;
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
