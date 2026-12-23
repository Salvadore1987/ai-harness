import { describe, expect, it } from 'vitest';
import { defaultPrefs, type Prefs } from '@shared/prefs';
import type { SessionSummary } from '@shared/protocol';
import {
  draftPlacement,
  listedDirectories,
  prunePins,
  recentSessions,
  sidebarSessions,
} from './sessions';

function summary(
  sessionId: string,
  title: string,
  createdAt = '2026-12-17T10:00:00Z',
): SessionSummary {
  return {
    sessionId,
    title,
    provider: 'ollama',
    model: 'qwen3.5:27b',
    createdAt,
    messageCount: 2,
  };
}

const CHATS = '/home/.harness/chats';
const PROJECTS = [
  { path: '/work/app', name: 'app' },
  { path: '/work/lib', name: 'lib' },
];

describe('sidebarSessions', () => {
  it('splits chats and project sessions and moves pinned ones out, newest first', () => {
    // Arrange
    const byCwd = {
      [CHATS]: [summary('c1', 'Чат', '2026-12-17T09:00:00Z'), summary('c2', 'Другой')],
      '/work/app': [summary('a1', 'App', '2026-12-17T11:00:00Z'), summary('a2', 'App 2')],
      '/work/lib': [summary('l1', 'Lib')],
    };
    const pins = [
      { sessionId: 'c1', cwd: CHATS },
      { sessionId: 'a1', cwd: '/work/app' },
    ];

    // Act
    const result = sidebarSessions(byCwd, pins, {}, CHATS, PROJECTS);

    // Assert
    expect(result.pinned.map((item) => [item.sessionId, item.project])).toEqual([
      ['a1', 'app'],
      ['c1', null],
    ]);
    expect(result.chats.map((item) => item.sessionId)).toEqual(['c2']);
    expect(result.projects['/work/app']?.map((item) => item.sessionId)).toEqual(['a2']);
    expect(result.projects['/work/lib']?.map((item) => item.cwd)).toEqual(['/work/lib']);
  });

  it('leaves out folders that are neither the chats nor a project', () => {
    // Arrange
    const byCwd = { '/gone': [summary('g1', 'Старый')] };
    const pins = [{ sessionId: 'g1', cwd: '/gone' }];

    // Act
    const result = sidebarSessions(byCwd, pins, {}, CHATS, PROJECTS);

    // Assert
    expect(result.pinned).toEqual([]);
    expect(result.chats).toEqual([]);
    expect(result.projects).toEqual({ '/work/app': [], '/work/lib': [] });
  });

  it('prefers local titles and names untitled sessions', () => {
    // Arrange
    const byCwd = { [CHATS]: [summary('a', 'Harness title'), summary('b', '  ')] };

    // Act
    const result = sidebarSessions(byCwd, [], { a: 'Мой заголовок' }, CHATS, []);

    // Assert
    expect(result.chats.map((item) => item.title)).toEqual(['Мой заголовок', 'Без названия']);
  });
});

describe('listedDirectories', () => {
  it('lists the chats, the context, expanded projects and projects with pins, once each', () => {
    // Arrange
    const prefs: Prefs = {
      ...defaultPrefs(),
      projects: [...PROJECTS, { path: '/work/docs', name: 'docs' }],
      activeProject: '/work/lib',
      expandedProjects: ['/work/app', '/work/lib'],
      pinned: [
        { sessionId: 'd1', cwd: '/work/docs' },
        { sessionId: 'a1', cwd: '/work/app' },
        { sessionId: 'g1', cwd: '/gone' },
      ],
    };

    // Act
    const folders = listedDirectories(prefs, CHATS);

    // Assert
    expect(folders).toEqual([CHATS, '/work/lib', '/work/app', '/work/docs']);
  });

  it('lists nothing for the chats while their folder is unknown', () => {
    // Arrange
    const prefs = defaultPrefs();

    // Act
    const folders = listedDirectories(prefs, null);

    // Assert
    expect(folders).toEqual([]);
  });
});

describe('prunePins', () => {
  it('drops pins of deleted sessions in this project only', () => {
    // Arrange
    const pins = [
      { sessionId: 'kept', cwd: '/p' },
      { sessionId: 'gone', cwd: '/p' },
      { sessionId: 'elsewhere', cwd: '/other' },
    ];

    // Act
    const result = prunePins(pins, '/p', [summary('kept', 'K')]);

    // Assert
    expect(result.map((pin) => pin.sessionId)).toEqual(['kept', 'elsewhere']);
  });
});

describe('draftPlacement', () => {
  it('places a chat that is not stored yet among the chats', () => {
    // Arrange
    const session = { sessionId: 'new', cwd: CHATS };
    const byCwd = { [CHATS]: [summary('c1', 'Чат')] };

    // Act
    const draft = draftPlacement(session, byCwd, CHATS, PROJECTS);

    // Assert
    expect(draft).toEqual({ project: null, title: 'Новый чат' });
  });

  it('places a project session that is not stored yet in its project', () => {
    // Arrange
    const session = { sessionId: null, cwd: '/work/lib' };

    // Act
    const draft = draftPlacement(session, {}, CHATS, PROJECTS);

    // Assert
    expect(draft).toEqual({ project: '/work/lib', title: 'Новая сессия' });
  });

  it('shows no draft for a stored session, no session or an unknown folder', () => {
    // Arrange
    const byCwd = { [CHATS]: [summary('c1', 'Чат')] };
    const stored = { sessionId: 'c1', cwd: CHATS };
    const unknown = { sessionId: 'x', cwd: '/elsewhere' };

    // Act
    const drafts = [
      draftPlacement(stored, byCwd, CHATS, PROJECTS),
      draftPlacement(null, byCwd, CHATS, PROJECTS),
      draftPlacement(unknown, byCwd, CHATS, PROJECTS),
    ];

    // Assert
    expect(drafts).toEqual([null, null, null]);
  });
});

describe('recentSessions', () => {
  const item = (sessionId: string, createdAt: string) => ({
    sessionId,
    title: sessionId,
    provider: 'ollama' as const,
    createdAt,
    pinned: false,
    cwd: '/x',
    project: null,
  });

  it('takes the newest sessions of the pinned, the chats and every project', () => {
    // Arrange
    const groups = {
      pinned: [item('pin', '2026-12-20T10:00:00Z')],
      chats: [item('chat', '2026-12-22T10:00:00Z'), item('old', '2026-12-01T10:00:00Z')],
      projects: { '/app': [item('app', '2026-12-21T10:00:00Z')] },
    };

    // Act
    const recent = recentSessions(groups);

    // Assert
    expect(recent.map((session) => session.sessionId)).toEqual(['chat', 'app', 'pin']);
  });
});
