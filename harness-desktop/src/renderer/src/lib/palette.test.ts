import { describe, expect, it } from 'vitest';
import { filterPalette, type PaletteEntry } from './palette';

function entry(
  id: string,
  group: PaletteEntry['group'],
  label: string,
  keywords?: string,
): PaletteEntry {
  return {
    id,
    group,
    label,
    ...(keywords === undefined ? {} : { keywords }),
    run: () => undefined,
  };
}

const entries = [
  entry('s1', 'Сессии', 'Сжатие истории сессии'),
  entry('c1', 'Команды', 'Удалить старые сессии проекта', '/purge'),
  entry('c2', 'Команды', 'Новая сессия', '/new'),
  entry('p1', 'Проекты', 'smart-cash', '/work/smart-cash'),
  entry('s2', 'Сессии', 'Как работает сжатие в ADR-004'),
];

describe('filterPalette', () => {
  it('returns everything grouped as commands, projects, sessions for an empty query', () => {
    // Act
    const result = filterPalette(entries, '  ');

    // Assert
    expect(result.map((item) => item.id)).toEqual(['c1', 'c2', 'p1', 's1', 's2']);
  });

  it('matches every word in label or keywords, case- and ё-insensitive', () => {
    // Act
    const byWords = filterPalette(entries, 'СЕССИИ старые');
    const byKeyword = filterPalette(entries, '/purge');
    const byYo = filterPalette(entries, 'сжатие');

    // Assert
    expect(byWords.map((item) => item.id)).toEqual(['c1']);
    expect(byKeyword.map((item) => item.id)).toEqual(['c1']);
    expect(byYo.map((item) => item.id)).toEqual(['s1', 's2']);
  });

  it('puts labels that start with the query first within a group', () => {
    // Arrange
    const sessions = [entry('x', 'Сессии', 'Обработка сжатия'), entry('y', 'Сессии', 'Сжатие')];

    // Act
    const result = filterPalette(sessions, 'сжат');

    // Assert
    expect(result.map((item) => item.id)).toEqual(['y', 'x']);
  });

  it('puts skills after the commands and finds them by their description', () => {
    // Arrange
    const withSkills = [
      ...entries,
      {
        ...entry('k1', 'Skills', '/commit-message', 'skill'),
        detail: 'Пишет сообщение коммита',
      },
    ];

    // Act
    const all = filterPalette(withSkills, '');
    const byDescription = filterPalette(withSkills, 'сообщение коммита');

    // Assert
    expect(all.map((item) => item.id)).toEqual(['c1', 'c2', 'k1', 'p1', 's1', 's2']);
    expect(byDescription.map((item) => item.id)).toEqual(['k1']);
  });
});
