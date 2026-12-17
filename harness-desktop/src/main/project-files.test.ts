import { mkdir, mkdtemp, rm, symlink, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { listProjectFolder, relativeToProject } from './project-files';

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
