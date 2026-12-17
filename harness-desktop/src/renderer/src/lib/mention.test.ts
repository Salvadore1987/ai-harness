import { describe, expect, it } from 'vitest';
import { completeMention, insertMentions, matchEntries, mentionAt } from './mention';

describe('mentionAt', () => {
  it('finds the path typed after @ and splits folder and name', () => {
    // Arrange
    const text = 'Объясни @src/main/ind';

    // Act
    const query = mentionAt(text, text.length);

    // Assert
    expect(query).toEqual({ start: 8, end: text.length, parent: 'src/main/', prefix: 'ind' });
  });

  it('ignores @ inside a word, after a space and in e-mail addresses', () => {
    // Arrange
    const cases = ['user@host', '@README.md дальше', 'a@@b'];

    // Act
    const results = cases.map((text) => mentionAt(text, text.length));

    // Assert
    expect(results).toEqual([null, null, null]);
  });

  it('opens right after a bare @', () => {
    // Arrange
    const text = 'см. @';

    // Act
    const query = mentionAt(text, text.length);

    // Assert
    expect(query).toEqual({ start: 4, end: 5, parent: '', prefix: '' });
  });
});

describe('matchEntries', () => {
  const entries = [
    { name: 'src', directory: true },
    { name: '.github', directory: true },
    { name: 'README.md', directory: false },
    { name: 'my notes.md', directory: false },
  ];

  it('matches the prefix case-insensitively and hides dotfiles and unmentionable names', () => {
    // Arrange
    const prefixes = ['', 're', '.g'];

    // Act
    const names = prefixes.map((prefix) => matchEntries(entries, prefix).map((e) => e.name));

    // Assert
    expect(names).toEqual([['src', 'README.md'], ['README.md'], ['.github']]);
  });
});

describe('completeMention', () => {
  it('ends a file with a space and keeps a folder open', () => {
    // Arrange
    const text = 'Посмотри @sr и всё';
    const query = { start: 9, end: 12, parent: '', prefix: 'sr' };

    // Act
    const folder = completeMention(text, query, { name: 'src', directory: true });
    const file = completeMention(
      '@READ',
      { start: 0, end: 5, parent: '', prefix: 'READ' },
      {
        name: 'README.md',
        directory: false,
      },
    );

    // Assert
    expect(folder).toEqual({ text: 'Посмотри @src/ и всё', caret: 14 });
    expect(file).toEqual({ text: '@README.md ', caret: 11 });
  });
});

describe('insertMentions', () => {
  it('inserts mentions at the caret separated by spaces', () => {
    // Arrange
    const text = 'Сравни и объясни';

    // Act
    const result = insertMentions(text, 6, ['a.ts', 'b/c.ts']);

    // Assert
    expect(result).toEqual({ text: 'Сравни @a.ts @b/c.ts и объясни', caret: 21 });
  });
});
