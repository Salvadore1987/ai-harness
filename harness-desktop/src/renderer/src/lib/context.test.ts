import { describe, expect, it } from 'vitest';
import type { ContextSection } from '@shared/protocol';
import { barShares, sectionTokens, tokens } from './context';

const SECTIONS: ContextSection[] = [
  { kind: 'base', tokens: 100 },
  { kind: 'memory', tokens: 0 },
  { kind: 'history', tokens: 300 },
];

describe('context usage', () => {
  it('declines the word after the number', () => {
    // Act
    const texts = [0, 1, 203, 215, 14_400].map(tokens);

    // Assert
    expect(texts).toEqual([
      '0 токенов',
      '1 токен',
      '203 токена',
      '215 токенов',
      '14\u00a0400 токенов',
    ]);
  });

  it('shares the used part of the bar and skips empty sections', () => {
    // Act
    const shares = barShares(SECTIONS, 40);

    // Assert
    expect(shares).toEqual([
      { kind: 'base', width: 10 },
      { kind: 'history', width: 30 },
    ]);
    expect(barShares([], 0)).toEqual([]);
  });

  it('counts a missing section as empty', () => {
    // Act
    const knowledge = sectionTokens(SECTIONS, 'knowledge');

    // Assert
    expect(knowledge).toBe(0);
    expect(sectionTokens(SECTIONS, 'history')).toBe(300);
  });
});
