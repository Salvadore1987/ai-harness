import { describe, expect, it } from 'vitest';
import type { KnowledgeCollection, SessionSummary } from '@shared/protocol';
import { formatSize, foundSources, knowledgeGroups, sourceSession } from './knowledge';

describe('foundSources', () => {
  it('reads the header of every fragment and ignores its text', () => {
    // Arrange
    const output = [
      '[docs] /work/My docs/run, build.md, lines 3-12, similarity 0.61',
      'Порт 7431, lines 1-2',
      '',
      '[conversations] 0193aaaa-0001, lines 1-4, similarity -0.02',
      '[x] not a header',
    ].join('\n');

    // Act
    const sources = foundSources(output);

    // Assert
    expect(sources).toEqual([
      {
        collection: 'docs',
        source: '/work/My docs/run, build.md',
        startLine: 3,
        endLine: 12,
        score: 0.61,
      },
      {
        collection: 'conversations',
        source: '0193aaaa-0001',
        startLine: 1,
        endLine: 4,
        score: -0.02,
      },
    ]);
    expect(foundSources('Nothing found')).toEqual([]);
  });
});

describe('sourceSession', () => {
  it('finds a stored session and prefers its local title', () => {
    // Arrange
    const sessions = { '/chats': [{ sessionId: 's1', title: 'Вопрос' } as SessionSummary] };

    // Act
    const stored = sourceSession('s1', sessions, {});
    const renamed = sourceSession('s1', sessions, { s1: 'Моё имя' });
    const file = sourceSession('/work/a.md', sessions, {});

    // Assert
    expect(stored).toEqual({ sessionId: 's1', cwd: '/chats', title: 'Вопрос' });
    expect(renamed?.title).toBe('Моё имя');
    expect(file).toBeNull();
  });
});

describe('knowledgeGroups', () => {
  it('lists the global group, every project and projects only the harness knows', () => {
    // Arrange
    const of = (name: string, project: string | null) => ({ name, project }) as KnowledgeCollection;

    // Act
    const groups = knowledgeGroups(
      [of('notes', null), of('docs', '/work/lib')],
      [{ path: '/work/app', name: 'Приложение' }],
    );

    // Assert
    expect(groups.map((group) => [group.label, group.collections.map((c) => c.name)])).toEqual([
      ['Общие', ['notes']],
      ['Приложение', []],
      ['lib', ['docs']],
    ]);
  });
});

describe('formatSize', () => {
  it('picks the unit', () => {
    // Act
    const sizes = [0, 512, 3482, 12 * 1024 * 1024].map(formatSize);

    // Assert
    expect(sizes).toEqual(['0 Б', '512 Б', '3,4 КБ', '12 МБ']);
  });
});
