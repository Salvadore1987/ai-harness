import { describe, expect, it } from 'vitest';
import { relativeTime } from './time';

describe('relativeTime', () => {
  const now = new Date(2026, 11, 17, 15, 0, 0);

  it('describes recent moments in minutes and hours', () => {
    // Act
    const values = [
      relativeTime(new Date(2026, 11, 17, 14, 59, 40).toISOString(), now),
      relativeTime(new Date(2026, 11, 17, 14, 35).toISOString(), now),
      relativeTime(new Date(2026, 11, 17, 9, 0).toISOString(), now),
    ];

    // Assert
    expect(values).toEqual(['только что', '25 мин назад', '6 ч назад']);
  });

  it('says yesterday, then a date, with the year only for other years', () => {
    // Act
    const yesterday = relativeTime(new Date(2026, 11, 16, 23, 0).toISOString(), now);
    const thisYear = relativeTime(new Date(2026, 11, 3, 12, 0).toISOString(), now);
    const lastYear = relativeTime(new Date(2025, 11, 3, 12, 0).toISOString(), now);

    // Assert
    expect(yesterday).toBe('вчера');
    expect(thisYear).toMatch(/^3 дек/);
    expect(lastYear).toMatch(/2025/);
  });

  it('returns an empty string for an invalid time', () => {
    // Act
    const value = relativeTime('not a date', now);

    // Assert
    expect(value).toBe('');
  });
});
