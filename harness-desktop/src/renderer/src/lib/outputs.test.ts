import { describe, expect, it } from 'vitest';
import type { AssistantEntry, ChatEntry, ToolBlock } from './chat';
import { baseName, outputPath, previewFormat, projectRelative, sessionOutputs } from './outputs';

const CWD = '/work/app';

function tool(
  name: string,
  args: Record<string, unknown>,
  output: string,
  options: { ok?: boolean; diff?: string } = {},
): ToolBlock {
  return {
    type: 'tool',
    callId: `${name}-${output}`,
    name,
    arguments: JSON.stringify(args),
    result: {
      ok: options.ok ?? true,
      output,
      truncated: false,
      durationMs: 5,
      diff: options.diff ?? null,
    },
  };
}

function turn(...blocks: ToolBlock[]): AssistantEntry {
  return {
    kind: 'assistant',
    key: `turn-${String(blocks.length)}`,
    turnId: null,
    blocks,
    phase: 'completed',
    error: null,
    finishedAt: null,
    durationMs: null,
  };
}

const DIFF = '--- a/README.md\n+++ b/README.md\n@@ -1 +1,2 @@\n-old\n+new\n+more\n';

describe('sessionOutputs', () => {
  it('lists written, edited and saved files, the latest first', () => {
    // Arrange
    const entries: ChatEntry[] = [
      { kind: 'user', key: 'u1', text: 'go' },
      turn(
        tool(
          'write_file',
          { path: 'src/App.java', content: 'x' },
          'Created src/App.java (12 lines)',
        ),
        tool('edit_file', { path: 'README.md' }, 'Edited README.md', { diff: DIFF }),
        tool('save_answer', { path: 'answer.md' }, 'Saved 300 characters to /work/app/answer.md'),
      ),
    ];

    // Act
    const outputs = sessionOutputs(entries, CWD);

    // Assert
    expect(outputs.map((item) => [item.path, item.kind])).toEqual([
      ['answer.md', 'answer'],
      ['README.md', 'edited'],
      ['src/App.java', 'created'],
    ]);
    expect(outputs[1]).toMatchObject({ name: 'README.md', added: 2, removed: 1, diff: DIFF });
    expect(outputs[2]).toMatchObject({ name: 'App.java', lines: 12, revision: 1 });
  });

  it('merges calls on the same file: created stays created, edits add up', () => {
    // Arrange
    const entries: ChatEntry[] = [
      turn(tool('write_file', { path: './notes.md' }, 'Created ./notes.md (3 lines)')),
      turn(
        tool('edit_file', { path: '/work/app/notes.md' }, 'Edited notes.md', { diff: DIFF }),
        tool('edit_file', { path: 'notes.md' }, 'Edited notes.md', { diff: DIFF }),
      ),
    ];

    // Act
    const outputs = sessionOutputs(entries, CWD);

    // Assert
    expect(outputs).toEqual([
      {
        path: 'notes.md',
        name: 'notes.md',
        kind: 'created',
        lines: 3,
        added: 4,
        removed: 2,
        diff: DIFF,
        revision: 3,
      },
    ]);
  });

  it('skips failed calls and other tools', () => {
    // Arrange
    const entries: ChatEntry[] = [
      turn(
        tool('write_file', { path: 'a.txt' }, 'a.txt is a directory', { ok: false }),
        tool('read_file', { path: 'b.txt' }, 'content'),
        tool('edit_file', { path: 'c.txt' }, 'oldText not found in c.txt'),
      ),
    ];

    // Act
    const outputs = sessionOutputs(entries, CWD);

    // Assert
    expect(outputs).toEqual([]);
  });

  it('marks an existing file overwritten', () => {
    // Arrange
    const entries: ChatEntry[] = [
      turn(tool('write_file', { path: 'pom.xml' }, 'Overwrote pom.xml (40 lines)')),
    ];

    // Act
    const outputs = sessionOutputs(entries, CWD);

    // Assert
    expect(outputs[0]).toMatchObject({ kind: 'overwritten', lines: 40 });
  });
});

describe('outputPath', () => {
  it('names the file a successful file tool wrote', () => {
    // Arrange
    const blocks = [
      tool('write_file', { path: '/work/app/a.md' }, 'Created /work/app/a.md (1 lines)'),
      tool('save_answer', {}, 'Saved 10 characters to /work/app/answer-1.md'),
      tool('write_file', { path: 'b.md' }, 'disk full', { ok: false }),
      tool('read_file', { path: 'c.md' }, 'text'),
    ];

    // Act
    const paths = blocks.map((block) => outputPath(block, CWD));

    // Assert
    expect(paths).toEqual(['a.md', 'answer-1.md', null, null]);
  });
});

describe('paths', () => {
  it('makes paths inside the project relative and keeps the rest', () => {
    // Arrange
    const paths = ['/work/app/src/A.java', './a.md', '/tmp/out.txt', '/work/application/x'];

    // Act
    const relative = paths.map((path) => projectRelative(path, CWD));

    // Assert
    expect(relative).toEqual(['src/A.java', 'a.md', '/tmp/out.txt', '/work/application/x']);
    expect(baseName('src/main/A.java')).toBe('A.java');
  });

  it('picks markdown or a highlighting language by the file name', () => {
    // Arrange
    const paths = ['docs/README.md', 'src/App.tsx', 'Dockerfile', '.gitignore', 'LICENSE'];

    // Act
    const formats = paths.map(previewFormat);

    // Assert
    expect(formats).toEqual([
      { markdown: true, language: 'markdown' },
      { markdown: false, language: 'tsx' },
      { markdown: false, language: 'dockerfile' },
      { markdown: false, language: '' },
      { markdown: false, language: '' },
    ]);
  });
});
