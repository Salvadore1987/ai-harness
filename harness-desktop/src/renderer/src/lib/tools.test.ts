import { describe, expect, it } from 'vitest';
import {
  groupTools,
  agentAnswer,
  agentCall,
  diffLines,
  diffStats,
  formatArguments,
  formatDuration,
  mainArgument,
  skillName,
  toolKind,
  changesFiles,
  toolLabel,
  toolTitle,
} from './tools';

describe('tool presentation', () => {
  it('maps built-in and MCP tools to kinds', () => {
    // Arrange
    const names = ['read_file', 'run_command', 'mcp__github__list_issues', 'unknown'];

    // Act
    const kinds = names.map(toolKind);

    // Assert
    expect(kinds).toEqual(['read', 'command', 'mcp', 'other']);
  });

  it('shows MCP tools as server and tool', () => {
    // Arrange
    const name = 'mcp__github__create_issue';

    // Act
    const title = toolTitle(name);

    // Assert
    expect(title).toBe('github · create_issue');
    expect(toolTitle('read_file')).toBe('read_file');
  });

  it('picks the argument that says what the call is about', () => {
    // Arrange
    const command = '{"timeoutSeconds":30,"command":"ls  -la\\nsrc"}';

    // Act
    const argument = mainArgument(command);

    // Assert
    expect(argument).toBe('ls -la src');
    expect(mainArgument('{"limit":3,"owner":"me"}')).toBe('me');
    expect(mainArgument('not json')).toBe('');
    expect(mainArgument(`{"path":"${'a'.repeat(200)}"}`)).toHaveLength(120);
  });

  it('indents JSON arguments and keeps other text', () => {
    // Arrange
    const json = '{"path":"a"}';

    // Act
    const formatted = formatArguments(json);

    // Assert
    expect(formatted).toBe('{\n  "path": "a"\n}');
    expect(formatArguments('{}')).toBe('');
    expect(formatArguments('raw')).toBe('raw');
  });
});

describe('skillName', () => {
  it('reads the skill a skill call loads', () => {
    // Arrange
    const calls = ['{"name":" review "}', '{"name":3}', 'не JSON'];

    // Act
    const names = calls.map(skillName);

    // Assert
    expect(names).toEqual(['review', '', '']);
  });
});

describe('agent calls', () => {
  it('reads the agent and the task of a call', () => {
    // Arrange
    const calls = ['{"agent":"reader","task":"прочитай"}', '{"agent":1}', 'не JSON'];

    // Act
    const read = calls.map(agentCall);

    // Assert
    expect(read).toEqual([
      { agent: 'reader', task: 'прочитай' },
      { agent: '', task: '' },
      { agent: '', task: '' },
    ]);
  });

  it('takes the totals off the answer, and leaves an answer without them', () => {
    // Arrange
    const output = 'Итог\n\n[reader: 1200 prompt tokens, 34 completion tokens, 7 s]';

    // Act
    const read = agentAnswer(output);

    // Assert
    expect(read).toEqual({
      answer: 'Итог',
      totals: { promptTokens: 1200, completionTokens: 34, durationMs: 7000 },
    });
    expect(agentAnswer('Cancelled by the user')).toEqual({
      answer: 'Cancelled by the user',
      totals: null,
    });
  });
});

describe('diff', () => {
  const diff = '--- a/x\n+++ b/x\n@@ -1,2 +1,2 @@\n keep\n-old\n+new\n+more\n';

  it('classifies lines', () => {
    // Arrange
    const expected = ['meta', 'meta', 'hunk', 'context', 'del', 'add', 'add'];

    // Act
    const kinds = diffLines(diff).map((line) => line.kind);

    // Assert
    expect(kinds).toEqual(expected);
  });

  it('counts added and removed lines', () => {
    // Arrange
    const input = diff;

    // Act
    const stats = diffStats(input);

    // Assert
    expect(stats).toEqual({ added: 2, removed: 1 });
  });
});

describe('formatDuration', () => {
  it('uses milliseconds, seconds and minutes', () => {
    // Arrange
    const values = [850, 12_340, 60_000, 125_000];

    // Act
    const formatted = values.map(formatDuration);

    // Assert
    expect(formatted).toEqual(['850 мс', '12,3 с', '1 мин', '2 мин 5 с']);
  });
});

describe('toolLabel', () => {
  it.each([
    ['read_file', 'Чтение файлов'],
    ['run_command', 'Выполнение команд'],
    ['mcp__clock__now', 'clock · now'],
    ['unknown_tool', 'unknown_tool'],
  ])('toolLabel_%s_IsReadable', (name, expected) => {
    // Arrange / Act
    const label = toolLabel(name);

    // Assert
    expect(label).toBe(expected);
  });
});

describe('changesFiles', () => {
  it.each([
    ['read_file', false],
    ['knowledge_search', false],
    ['write_file', true],
    ['save_answer', true],
    ['mcp__clock__now', true],
  ])('changesFiles_%s_%s', (name, expected) => {
    // Arrange / Act
    const changes = changesFiles(name);

    // Assert
    expect(changes).toBe(expected);
  });
});

describe('groupTools', () => {
  it('puts tools of no group with the agent ones and drops empty groups', () => {
    // Arrange
    const tools = ['present_plan', 'grep', 'read_file', 'run_command'].map((name) => ({ name }));

    // Act
    const groups = groupTools(tools);

    // Assert
    expect(groups).toEqual([
      { title: 'Файлы', tools: [{ name: 'grep' }, { name: 'read_file' }] },
      { title: 'Команды и сеть', tools: [{ name: 'run_command' }] },
      { title: 'Агент', tools: [{ name: 'present_plan' }] },
    ]);
  });
});
