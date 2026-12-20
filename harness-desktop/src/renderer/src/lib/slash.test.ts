import { describe, expect, it } from 'vitest';
import type { SkillSummary } from '@shared/protocol';
import {
  SLASH_COMMANDS,
  matchCommands,
  matchSkills,
  parseSlash,
  skillCall,
  slashPrefix,
} from './slash';

function skill(name: string, source: SkillSummary['source'] = 'global'): SkillSummary {
  return { name, description: `Skill ${name}`, source, path: `/skills/${name}` };
}

const SKILLS = [skill('commit-message'), skill('init'), skill('review', 'project')];

describe('slash commands', () => {
  it('mirror the REPL commands without /exit and add /fork', () => {
    // Arrange
    const repl = [
      '/help',
      '/clear',
      '/fork',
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
      '/init',
      '/skills',
      '/skill',
      '/memory',
      '/remember',
      '/forget',
      '/kb',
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
    expect(names).toEqual(['/sessions', '/save', '/stop', '/skills', '/skill']);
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

  it('completes skills whose command no built-in takes', () => {
    // Arrange
    const prefixes = ['/', '/r', '/IN', '/x'];

    // Act
    const names = prefixes.map((prefix) => matchSkills(prefix, SKILLS).map((item) => item.name));

    // Assert
    expect(names).toEqual([['commit-message', 'review'], ['review'], [], []]);
  });

  it('calls a skill by its name, unless a built-in command has that name', () => {
    // Arrange
    const inputs = [
      { name: '/review', argument: 'src/main' },
      { name: '/commit-message', argument: '' },
      { name: '/init', argument: '' },
      { name: '/unknown', argument: 'x' },
    ];

    // Act
    const calls = inputs.map((input) => skillCall(input, SKILLS));

    // Assert
    expect(calls).toEqual([
      { skill: 'review', text: 'src/main' },
      { skill: 'commit-message', text: '' },
      null,
      null,
    ]);
  });

  it('/skill names the skill explicitly, even one the harness has to look up', () => {
    // Arrange
    const inputs = [
      { name: '/skill', argument: 'init  only docs' },
      { name: '/skill', argument: 'Fresh' },
      { name: '/skill', argument: '' },
    ];

    // Act
    const calls = inputs.map((input) => skillCall(input, SKILLS));

    // Assert
    expect(calls).toEqual([
      { skill: 'init', text: 'only docs' },
      { skill: 'fresh', text: '' },
      null,
    ]);
  });
});
