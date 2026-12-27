import { mkdir, mkdtemp, realpath, rm, symlink, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { ATTACH_LIMIT, PREVIEW_LIMIT } from '../shared/api';
import {
  attachable,
  knowledgeSourceOf,
  listProjectFolder,
  readProjectFile,
  relativeToProject,
} from './project-files';
import type { KnowledgeCollection } from '../shared/protocol';

describe('attachable', () => {
  it('takes small UTF-8 texts and skips the rest', async () => {
    // Arrange
    const base = await mkdtemp(join(tmpdir(), 'harness-attach-'));
    const path = (name: string) => join(base, name);
    await writeFile(path('мои заметки.md'), 'Привет');
    await writeFile(path('big.txt'), 'a'.repeat(ATTACH_LIMIT + 1));
    await writeFile(path('cp1251.txt'), Buffer.from([0xcf, 0xf0, 0xe8]));
    await writeFile(path('zero.bin'), Buffer.from([0x61, 0x00]));
    const skipped = ['big.txt', 'cp1251.txt', 'zero.bin', 'missing.txt'].map(path);

    // Act
    const picked = await attachable([path('мои заметки.md'), ...skipped, base]);

    // Assert
    expect(picked).toEqual({ files: [path('мои заметки.md')], skipped: [...skipped, base] });
    await rm(base, { recursive: true, force: true });
  });
});

describe('listProjectFolder', () => {
  let base: string;
  let root: string;

  beforeEach(async () => {
    base = await mkdtemp(join(tmpdir(), 'harness-files-'));
    root = join(base, 'project');
    await mkdir(join(root, 'src', 'main'), { recursive: true });
    await writeFile(join(root, 'README.md'), '# app');
    await writeFile(join(root, 'build.gradle.kts'), '');
    await writeFile(join(base, 'secret.txt'), 'x');
  });

  afterEach(async () => {
    await rm(base, { recursive: true, force: true });
  });

  it('lists folders first, then files by name', async () => {
    // Arrange
    const path = '';

    // Act
    const entries = await listProjectFolder(root, path);

    // Assert
    expect(entries).toEqual([
      { name: 'src', directory: true },
      { name: 'build.gradle.kts', directory: false },
      { name: 'README.md', directory: false },
    ]);
  });

  it('lists a nested folder', async () => {
    // Arrange
    const path = 'src/';

    // Act
    const entries = await listProjectFolder(root, path);

    // Assert
    expect(entries).toEqual([{ name: 'main', directory: true }]);
  });

  it('refuses folders outside the project, also through a symlink', async () => {
    // Arrange
    await symlink(base, join(root, 'escape'));

    // Act
    const results = await Promise.all([
      listProjectFolder(root, '../'),
      listProjectFolder(root, 'escape/'),
      listProjectFolder(root, base),
      listProjectFolder(root, 'missing/'),
    ]);

    // Assert
    expect(results).toEqual([[], [], [], []]);
  });
});

describe('relativeToProject', () => {
  it('keeps files inside the project and skips the rest', () => {
    // Arrange
    const files = [
      '/work/app/src/Main.java',
      '/work/app/README.md',
      '/work/other/x.md',
      '/work/app/my notes.md',
      '/work/app-two/y.md',
    ];

    // Act
    const picked = relativeToProject('/work/app', files);

    // Assert
    expect(picked).toEqual({
      files: ['src/Main.java', 'README.md'],
      skipped: ['/work/other/x.md', '/work/app/my notes.md', '/work/app-two/y.md'],
    });
  });
});

describe('readProjectFile', () => {
  let base: string;
  let root: string;

  beforeEach(async () => {
    base = await realpath(await mkdtemp(join(tmpdir(), 'harness-preview-')));
    root = join(base, 'project');
    await mkdir(join(root, 'docs'), { recursive: true });
    await writeFile(join(root, 'docs', 'notes.md'), '# Заметки\n');
    await writeFile(join(base, 'secret.txt'), 'x');
  });

  afterEach(async () => {
    await rm(base, { recursive: true, force: true });
  });

  it('reads a file by a relative or an absolute path inside the project', async () => {
    // Arrange
    const paths = ['docs/notes.md', join(root, 'docs', 'notes.md')];

    // Act
    const previews = await Promise.all(paths.map((path) => readProjectFile(root, path)));

    // Assert
    for (const preview of previews) {
      expect(preview).toEqual({
        ok: true,
        file: join(root, 'docs', 'notes.md'),
        content: '# Заметки\n',
        size: Buffer.byteLength('# Заметки\n'),
        truncated: false,
      });
    }
  });

  it('refuses files outside the project, also through a symlink', async () => {
    // Arrange
    await symlink(join(base, 'secret.txt'), join(root, 'link.txt'));

    // Act
    const direct = await readProjectFile(root, '../secret.txt');
    const linked = await readProjectFile(root, 'link.txt');

    // Assert
    expect(direct).toEqual({ ok: false, problem: 'outside' });
    expect(linked).toEqual({ ok: false, problem: 'outside' });
  });

  it('tells missing files, folders and binary files apart', async () => {
    // Arrange
    await writeFile(join(root, 'image.bin'), Buffer.from([0x89, 0x50, 0x00, 0x47]));

    // Act
    const missing = await readProjectFile(root, 'nope.txt');
    const folder = await readProjectFile(root, 'docs');
    const binary = await readProjectFile(root, 'image.bin');

    // Assert
    expect(missing).toEqual({ ok: false, problem: 'missing' });
    expect(folder).toEqual({ ok: false, problem: 'directory' });
    expect(binary).toEqual({ ok: false, problem: 'binary' });
  });

  it('finds the knowledge source of an absolute path, not of a neighbour or a session', () => {
    // Arrange
    const collection = {
      sources: [
        { kind: 'session', location: '/' },
        { kind: 'folder', location: '/work/docs' },
        { kind: 'file', location: '/work/notes.md' },
      ],
    } as KnowledgeCollection;
    const paths = [
      '/work/docs/a/b.md',
      '/work/notes.md',
      '/work/docs-2/b.md',
      '/work/docs/../secret.txt',
      'docs/b.md',
    ];

    // Act
    const sources = paths.map((path) => knowledgeSourceOf([collection], path));

    // Assert
    expect(sources).toEqual(['/work/docs', '/work/notes.md', null, null, null]);
  });

  it('reads only the beginning of a large file', async () => {
    // Arrange
    await writeFile(join(root, 'big.log'), 'a'.repeat(PREVIEW_LIMIT + 10));

    // Act
    const preview = await readProjectFile(root, 'big.log');

    // Assert
    expect(preview.ok && preview.truncated).toBe(true);
    expect(preview.ok && preview.content.length).toBe(PREVIEW_LIMIT);
  });
});
