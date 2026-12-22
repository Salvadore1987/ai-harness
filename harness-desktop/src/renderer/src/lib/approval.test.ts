import { describe, expect, it } from 'vitest';
import type { ApprovalRequest } from '@shared/protocol';
import { approvalDetails, approvalTitle } from './approval';

function question(patch: Partial<ApprovalRequest>): ApprovalRequest {
  return {
    turnId: 't1',
    approvalId: 'a1',
    name: 'run_command',
    arguments: '{}',
    reason: 'mode',
    ...patch,
  };
}

describe('approval question', () => {
  it('names the tool and warns about danger; a plan has its own title', () => {
    // Act & Assert
    expect(approvalTitle(question({ reason: 'dangerous_command' }))).toEqual({
      title: 'Разрешить «Выполнение команд»?',
      warning: 'Опасная команда',
    });
    expect(approvalTitle(question({ name: 'present_plan', reason: 'plan' })).title).toBe(
      'Выполнить план?',
    );
  });

  it('shows the command, the plan or the path of a diff alone, other arguments in full', () => {
    // Act & Assert
    expect(approvalDetails(question({ arguments: '{"command":"ls\\n-la"}' }))).toBe('ls\n-la');
    expect(approvalDetails(question({ reason: 'plan', arguments: '{"plan":"# План"}' }))).toBe(
      '# План',
    );
    expect(
      approvalDetails(
        question({ name: 'write_file', arguments: '{"path":"a.txt","content":"x"}', diff: '+x' }),
      ),
    ).toBe('a.txt');
    expect(approvalDetails(question({ arguments: '{"command":"ls","timeout":5}' }))).toContain(
      '"timeout": 5',
    );
    expect(approvalDetails(question({ arguments: 'не JSON' }))).toBe('не JSON');
  });

  it('makes characters that could hide a part of the command visible', () => {
    // Act
    const details = approvalDetails(
      question({ arguments: JSON.stringify({ command: 'rm \u202Ex\r\u001B[2K' }) }),
    );

    // Assert
    expect(details).toBe('rm \uFFFDx\uFFFD\uFFFD[2K');
  });
});
