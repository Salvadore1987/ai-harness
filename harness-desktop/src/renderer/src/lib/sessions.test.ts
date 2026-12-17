import { describe, expect, it } from 'vitest';
import type { SessionSummary } from '@shared/protocol';
import { prunePins, sidebarSessions } from './sessions';

function summary(sessionId: string, title: string): SessionSummary {
  return {
    sessionId,
    title,
    provider: 'ollama',
    model: 'qwen3.5:27b',
    createdAt: '2026-12-17T10:00:00Z',
    messageCount: 2,
  };
}

describe('sidebarSessions', () => {
  it('moves pinned sessions of the project out of recents and keeps the order', () => {
    // Arrange
    const sessions = [summary('a', 'A'), summary('b', 'B'), summary('c', 'C')];
    const pins = [
      { sessionId: 'b', cwd: '/p' },
      { sessionId: 'a', cwd: '/other' },
    ];

    // Act
    const result = sidebarSessions(sessions, pins, {}, '/p');

    // Assert
    expect(result.pinned.map((item) => item.sessionId)).toEqual(['b']);
    expect(result.recents.map((item) => item.sessionId)).toEqual(['a', 'c']);
  });

  it('prefers local titles and names untitled sessions', () => {
    // Arrange
    const sessions = [summary('a', 'Harness title'), summary('b', '  ')];

    // Act
    const result = sidebarSessions(sessions, [], { a: 'Мой заголовок' }, '/p');

    // Assert
    expect(result.recents.map((item) => item.title)).toEqual(['Мой заголовок', 'Без названия']);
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
