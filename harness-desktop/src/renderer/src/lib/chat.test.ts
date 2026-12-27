import { describe, expect, it } from 'vitest';
import type { HistoryMessage } from '@shared/protocol';
import {
  answerText,
  appendText,
  appendToolCall,
  applyToolResult,
  historyToEntries,
  lastAssistantKey,
  requestOf,
  settleTools,
  splitEditOutput,
  type AssistantEntry,
  type ChatEntry,
  type ToolOutcome,
} from './chat';

function assistantEntry(key: string): AssistantEntry {
  return {
    kind: 'assistant',
    key,
    turnId: null,
    blocks: [],
    phase: 'completed',
    error: null,
    finishedAt: null,
    durationMs: null,
  };
}

const OK: ToolOutcome = { ok: true, output: 'done', truncated: false, durationMs: 5, diff: null };

function message(
  role: HistoryMessage['role'],
  content: string,
  extra: Partial<HistoryMessage> = {},
) {
  const status = role === 'assistant' ? ('completed' as const) : null;
  return {
    role,
    content,
    toolCalls: [],
    toolCallId: null,
    toolName: null,
    toolError: false,
    status,
    ...extra,
  };
}

describe('appendText', () => {
  it('merges fragments of the same type and starts a new block on a change', () => {
    // Arrange
    let blocks = appendText([], 'thinking', 'Ду');
    blocks = appendText(blocks, 'thinking', 'маю');

    // Act
    blocks = appendText(blocks, 'text', 'Ответ');

    // Assert
    expect(blocks).toEqual([
      { type: 'thinking', text: 'Думаю' },
      { type: 'text', text: 'Ответ' },
    ]);
  });

  it('ignores empty fragments', () => {
    // Arrange
    const blocks = appendText([], 'text', 'a');

    // Act
    const result = appendText(blocks, 'thinking', '');

    // Assert
    expect(result).toEqual([{ type: 'text', text: 'a' }]);
  });
});

describe('applyToolResult', () => {
  it('attaches the result to its pending call', () => {
    // Arrange
    const blocks = appendToolCall([], { callId: 'c1', name: 'read_file', arguments: '{}' });

    // Act
    const result = applyToolResult(blocks, 'c1', 'read_file', OK);

    // Assert
    expect(result).toEqual([
      { type: 'tool', callId: 'c1', name: 'read_file', arguments: '{}', result: OK },
    ]);
  });

  it('gives a result without a known call a card of its own', () => {
    // Arrange
    const blocks = appendText([], 'text', 'x');

    // Act
    const result = applyToolResult(blocks, 'c9', 'grep', OK);

    // Assert
    expect(result.at(-1)).toEqual({
      type: 'tool',
      callId: 'c9',
      name: 'grep',
      arguments: '{}',
      result: OK,
    });
  });
});

describe('settleTools', () => {
  it('marks calls without a result as failed', () => {
    // Arrange
    const blocks = appendToolCall([], { callId: 'c1', name: 'run_command', arguments: '{}' });

    // Act
    const [block] = settleTools(blocks);

    // Assert
    expect(block).toMatchObject({ type: 'tool', result: { ok: false, output: '' } });
  });
});

describe('historyToEntries', () => {
  it('shows attached files by name and keeps the stored text for a retry', () => {
    // Arrange
    const stored =
      'Сравни с @src/A.java\n\n<file path="src/A.java">\nclass A {}\n</file>' +
      '\n\n<file path="мои заметки.md">\n# Заметки\n</file>';

    // Act
    const entries = historyToEntries([message('user', stored), message('assistant', 'Готово.')]);

    // Assert
    expect(entries[0]).toMatchObject({
      text: 'Сравни с @src/A.java',
      files: ['мои заметки.md'],
    });
    expect(requestOf(entries, entries[1]?.key ?? '')).toEqual({
      kind: 'message',
      text: stored,
      skill: null,
    });
  });

  it('groups assistant messages and tool results of a turn into one entry', () => {
    // Arrange
    const messages = [
      message('user', 'Поправь README'),
      message('assistant', 'Смотрю файл.', {
        toolCalls: [{ callId: 'c1', name: 'edit_file', arguments: '{"path":"README.md"}' }],
      }),
      message('tool_result', 'Edited README.md\n--- a\n+++ b\n-x\n+y\n', {
        toolCallId: 'c1',
        toolName: 'edit_file',
      }),
      message('assistant', 'Готово.'),
      message('user', 'Спасибо'),
    ];

    // Act
    const entries = historyToEntries(messages);

    // Assert
    expect(entries.map((entry) => entry.kind)).toEqual(['user', 'assistant', 'user']);
    const assistant = entries[1] as AssistantEntry;
    expect(assistant.phase).toBe('completed');
    expect(assistant.blocks).toEqual([
      { type: 'text', text: 'Смотрю файл.' },
      {
        type: 'tool',
        callId: 'c1',
        name: 'edit_file',
        arguments: '{"path":"README.md"}',
        result: {
          ok: true,
          output: 'Edited README.md',
          truncated: false,
          durationMs: null,
          diff: '--- a\n+++ b\n-x\n+y\n',
        },
      },
      { type: 'text', text: 'Готово.' },
    ]);
    expect(new Set(entries.map((entry) => entry.key)).size).toBe(3);
  });

  it('separates two assistant texts in a row as paragraphs', () => {
    // Arrange
    const messages = [
      message('user', 'q'),
      message('assistant', 'one'),
      message('assistant', 'two'),
    ];

    // Act
    const [, assistant] = historyToEntries(messages);

    // Assert
    expect((assistant as AssistantEntry).blocks).toEqual([{ type: 'text', text: 'one\n\ntwo' }]);
  });

  it('restores a stopped turn as stopped, with its failed tool', () => {
    // Arrange
    const messages = [
      message('user', 'Подожди минуту'),
      message('assistant', '', {
        toolCalls: [{ callId: 'c1', name: 'run_command', arguments: '{"command":"sleep 60"}' }],
      }),
      message('tool_result', 'exit code: 130', {
        toolCallId: 'c1',
        toolName: 'run_command',
        toolError: true,
      }),
      message('assistant', '', { status: 'cancelled' }),
    ];

    // Act
    const [, assistant] = historyToEntries(messages);

    // Assert
    const entry = assistant as AssistantEntry;
    expect(entry.phase).toBe('cancelled');
    expect(entry.blocks).toEqual([
      {
        type: 'tool',
        callId: 'c1',
        name: 'run_command',
        arguments: '{"command":"sleep 60"}',
        result: {
          ok: false,
          output: 'exit code: 130',
          truncated: false,
          durationMs: null,
          diff: null,
        },
      },
    ]);
  });
});

describe('splitEditOutput', () => {
  it('leaves other tools and outputs without a diff alone', () => {
    // Arrange
    const other = 'Edited a\n+x';

    // Act
    const forRead = splitEditOutput('read_file', other);
    const withoutDiff = splitEditOutput('edit_file', 'Edited a');

    // Assert
    expect(forRead).toEqual({ output: other, diff: null });
    expect(withoutDiff).toEqual({ output: 'Edited a', diff: null });
  });
});

describe('answer helpers', () => {
  const entries = historyToEntries([
    message('user', 'first'),
    message('assistant', 'A1'),
    message('user', 'second'),
    message('assistant', '  A2  ', {
      toolCalls: [{ callId: 'c', name: 'glob', arguments: '{}' }],
    }),
    message('assistant', 'A3'),
  ]);

  it('answerText joins text blocks without tools', () => {
    // Arrange
    const last = entries[3] as AssistantEntry;

    // Act
    const text = answerText(last);

    // Assert
    expect(text).toBe('A2\n\nA3');
  });

  it('requestOf finds the request an answer replies to', () => {
    // Arrange
    const key = entries[3]?.key ?? '';

    // Act
    const request = requestOf(entries, key);

    // Assert
    expect(request).toEqual({ kind: 'message', text: 'second', skill: null });
  });

  it('requestOf keeps the skill or the /init a command entry asked for', () => {
    // Arrange
    const commands: ChatEntry[] = [
      {
        kind: 'user',
        key: 'u1',
        text: '/review src',
        request: { kind: 'message', text: 'src', skill: 'review' },
      },
      assistantEntry('a1'),
      { kind: 'user', key: 'u2', text: '/init', request: { kind: 'init' } },
      assistantEntry('a2'),
    ];

    // Act
    const requests = [requestOf(commands, 'a1'), requestOf(commands, 'a2')];

    // Assert
    expect(requests).toEqual([{ kind: 'message', text: 'src', skill: 'review' }, { kind: 'init' }]);
  });

  it('lastAssistantKey is the latest answer', () => {
    // Arrange
    const expected = entries[3]?.key;

    // Act
    const key = lastAssistantKey(entries);

    // Assert
    expect(key).toBe(expected);
  });
});
