import { describe, expect, it } from 'vitest';
import type { AgentDefinition, AgentProblem } from '@shared/protocol';
import {
  agentNameError,
  emptyAgent,
  fieldProblems,
  freeAgentName,
  otherProblems,
  sameAgent,
  updateAgent,
} from './agents';

const REVIEWER: AgentDefinition = {
  ...emptyAgent('reviewer'),
  permissionMode: 'plan',
  extra: { color: 'red', memory: 'local' },
};

describe('agents', () => {
  it('names what is wrong with a name', () => {
    // Act
    const errors = ['', 'java-reviewer', 'ревьюер', 'a'.repeat(65)].map(agentNameError);

    // Assert
    expect(errors[0]).toBe('Введите имя агента');
    expect(errors[1]).toBeNull();
    expect(errors[2]).toContain('Недопустимые символы');
    expect(errors[3]).toContain('длиннее 64');
  });

  it('finds a free name that is never too long', () => {
    // Act
    const free = freeAgentName(['agent'], 'coder');
    const taken = freeAgentName(['agent', 'agent-2'], 'agent');
    const long = freeAgentName(['a'.repeat(64)], 'a'.repeat(64));

    // Assert
    expect([free, taken]).toEqual(['coder', 'agent-3']);
    expect(long).toBe(`${'a'.repeat(62)}-2`);
  });

  it('replaces an unknown value of a field and keeps the other fields of the file', () => {
    // Act
    const changed = updateAgent(REVIEWER, { memory: 'project', permissionMode: undefined });

    // Assert
    expect(changed.memory).toBe('project');
    expect(changed.extra).toEqual({ color: 'red' });
    expect('permissionMode' in changed).toBe(false);
  });

  it('sees no change when a value is put back', () => {
    // Act
    const without = updateAgent(REVIEWER, { permissionMode: undefined });
    const back = updateAgent(without, { permissionMode: 'plan' });

    // Assert
    expect(sameAgent(without, REVIEWER)).toBe(false);
    expect(sameAgent(back, REVIEWER)).toBe(true);
  });

  it('puts every problem under its field, the rest apart', () => {
    // Arrange
    const problems: AgentProblem[] = [
      { kind: 'field_required', detail: 'model', message: 'нет модели' },
      { kind: 'unknown_provider', detail: 'model', message: 'нет провайдера' },
      { kind: 'unknown_skill', detail: 'review', message: 'нет скилла' },
      { kind: 'invalid_value', detail: 'memory', message: 'не та память' },
      { kind: 'ignored_field', detail: 'tools', message: 'не применяется' },
    ];

    // Act
    const shown = (['model', 'provider', 'skills', 'memory'] as const).map((field) =>
      fieldProblems(problems, field),
    );

    // Assert
    expect(shown).toEqual([['нет модели'], ['нет провайдера'], ['нет скилла'], ['не та память']]);
    expect(otherProblems(problems)).toEqual(['не применяется']);
  });
});
