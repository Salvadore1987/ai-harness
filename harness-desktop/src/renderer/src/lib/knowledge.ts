/** Presentation of the knowledge base: found sources, groups of the settings, sizes. */
import { projectName, type Project } from '@shared/prefs';
import type { KnowledgeCollection, SessionSummary } from '@shared/protocol';

/** Name of the search tool (`SearchKnowledgeQuery.TOOL_NAME`); its hits are shown as cards. */
export const KNOWLEDGE_TOOL = 'knowledge_search';

export interface KnowledgeSourceHit {
  collection: string;
  /** Absolute path, id of a session, or the path inside an imported bundle. */
  source: string;
  startLine: number;
  endLine: number;
  score: number;
}

/** Header of a fragment, as `KnowledgeTools` prints it for the model. */
const HIT = /^\[([a-z0-9-]+)\] (.+), lines (\d+)-(\d+), similarity (-?\d\.\d{2})$/gm;

/** Sources in the output of a search, closest first; also works for restored sessions. */
export function foundSources(output: string): KnowledgeSourceHit[] {
  return [...output.matchAll(HIT)].map((match) => ({
    collection: match[1] ?? '',
    source: match[2] ?? '',
    startLine: Number(match[3]),
    endLine: Number(match[4]),
    score: Number(match[5]),
  }));
}

export interface SessionLink {
  sessionId: string;
  cwd: string;
  title: string;
}

/** The stored session a source names; `null` for a file or a session that is gone. */
export function sourceSession(
  source: string,
  sessionsByCwd: Readonly<Record<string, readonly SessionSummary[]>>,
  titles: Readonly<Record<string, string>>,
): SessionLink | null {
  for (const [cwd, sessions] of Object.entries(sessionsByCwd)) {
    const found = sessions.find((item) => item.sessionId === source);
    if (found !== undefined) {
      return { sessionId: source, cwd, title: titles[source] ?? found.title };
    }
  }
  return null;
}

export interface KnowledgeGroup {
  /** Project folder; `null` for the global collections. */
  project: string | null;
  label: string;
  collections: KnowledgeCollection[];
}

/**
 * Collections by scope: «Общие» first, then every project of the sidebar, also without
 * collections, so one can be created there, then projects only the harness knows.
 */
export function knowledgeGroups(
  collections: readonly KnowledgeCollection[],
  projects: readonly Project[],
): KnowledgeGroup[] {
  const groups: KnowledgeGroup[] = [
    { project: null, label: 'Общие', collections: [] },
    ...projects.map(({ path, name }) => ({ project: path, label: name, collections: [] })),
  ];
  for (const collection of collections) {
    let group = groups.find((item) => item.project === collection.project);
    if (group === undefined) {
      const project = collection.project ?? '';
      group = { project, label: projectName(project), collections: [] };
      groups.push(group);
    }
    group.collections.push(collection);
  }
  return groups;
}

const decimals = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 1 });

/** `512 Б`, `3,4 КБ`, `12 МБ`. */
export function formatSize(bytes: number): string {
  const units = ['Б', 'КБ', 'МБ', 'ГБ'];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit++;
  }
  return `${decimals.format(value)} ${units[unit] ?? ''}`;
}
