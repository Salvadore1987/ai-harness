import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { defaultPrefs } from '../shared/prefs';
import { PrefsFile } from './prefs-file';

describe('PrefsFile', () => {
  let dir: string;

  beforeEach(async () => {
    dir = await mkdtemp(join(tmpdir(), 'harness-prefs-'));
  });

  afterEach(async () => {
    await rm(dir, { recursive: true, force: true });
  });

  it('returns defaults when the file does not exist or is broken', async () => {
    // Arrange
    const missing = new PrefsFile(join(dir, 'missing.json'));
    const brokenPath = join(dir, 'broken.json');
    await writeFile(brokenPath, '{not json');

    // Act
    const results = [await missing.load(), await new PrefsFile(brokenPath).load()];

    // Assert
    expect(results).toEqual([defaultPrefs(), defaultPrefs()]);
  });

  it('saves normalized settings into a nested folder and reads them back', async () => {
    // Arrange
    const file = new PrefsFile(join(dir, 'nested', 'prefs.json'));
    const prefs = { ...defaultPrefs(), projects: [{ path: '/work/app', name: 'app' }], junk: 1 };

    // Act
    await file.save(prefs);
    const loaded = await file.load();

    // Assert
    expect(loaded.projects).toEqual([{ path: '/work/app', name: 'app' }]);
    expect(await readFile(join(dir, 'nested', 'prefs.json'), 'utf-8')).not.toContain('junk');
  });

  it('applies queued saves in order, so the last one wins', async () => {
    // Arrange
    const file = new PrefsFile(join(dir, 'prefs.json'));
    const saves = ['/a', '/b', '/c'].map((path) =>
      file.save({ ...defaultPrefs(), projects: [{ path, name: path }] }),
    );

    // Act
    await Promise.all(saves);

    // Assert
    expect((await file.load()).projects).toEqual([{ path: '/c', name: '/c' }]);
  });
});
