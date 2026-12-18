import { describe, expect, it } from 'vitest';
import { SLASH_COMMANDS, matchCommands, parseSlash, slashPrefix } from './slash';

describe('slash commands', () => {
  it('mirror the REPL commands without /exit', () => {
    // Arrange
    const repl = [
      '/help',
      '/clear',
      '/sessions',
      '/purge',
      '/resume',
      '/compact',
      '/context',
      '/save',
      '/export',
      '/provider',
      '/model',
      '/list',
      '/ps',
      '/stop',
      '/think',
      '/mode',
      '/tools',
      '/memory',
      '/remember',
      '/forget',
    ];

    // Act
    const names = SLASH_COMMANDS.map((item) => item.name);

    // Assert
    expect(names).toEqual(repl);
  });

  it('opens the menu only while the command name is typed', () => {
    // Arrange
    const inputs = ['/mo', '/', '/model qwen', 'текст /mo', ''];

    // Act
    const prefixes = inputs.map(slashPrefix);

    // Assert
    expect(prefixes).toEqual(['/mo', '/', null, null, null]);
  });

  it('matches commands by name prefix', () => {
    // Arrange
    const prefix = '/s';

    // Act
    const names = matchCommands(prefix).map((item) => item.name);

    // Assert
    expect(names).toEqual(['/sessions', '/save', '/stop']);
  });

  it('parses the name and the trimmed argument', () => {
    // Arrange
    const inputs = ['  /Model  qwen3.5:27b ', '/think', 'привет'];

    // Act
    const parsed = inputs.map(parseSlash);

    // Assert
    expect(parsed).toEqual([
      { name: '/model', argument: 'qwen3.5:27b' },
      { name: '/think', argument: '' },
      null,
    ]);
  });
});
