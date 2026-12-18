import { mkdir, mkdtemp, rm, stat, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  openRules,
  openSkills,
  rulesFile,
  skillsFolder,
  type HarnessFileDeps,
} from './harness-files';

describe('harness file paths', () => {
  it('puts the global files into HARNESS_HOME', () => {
    // Act
    const rules = rulesFile('/Users/me/.harness', null);
    const skills = skillsFolder('/Users/me/.harness', null);

    // Assert
    expect(rules).toBe('/Users/me/.harness/INIT.md');
    expect(skills).toBe('/Users/me/.harness/skills');
  });

  it('puts the project files into the project folder', () => {
    // Act
    const rules = rulesFile('/Users/me/.harness', '/work/app');
    const skills = skillsFolder('/Users/me/.harness', '/work/app');

    // Assert
    expect(rules).toBe('/work/app/INIT.md');
    expect(skills).toBe('/work/app/.harness/skills');
  });
});

describe('opening harness files', () => {
  let root: string;
  let home: string;
  let project: string;
  let opened: string[];
  let deps: HarnessFileDeps;

  beforeEach(async () => {
    root = await mkdtemp(join(tmpdir(), 'harness-files-'));
    home = join(root, 'home');
    project = join(root, 'project');
    opened = [];
    deps = {
      home: () => Promise.resolve(home),
      isProject: (path) => Promise.resolve(path === project),
      openPath: vi.fn((path: string) => {
        opened.push(path);
        return Promise.resolve('');
      }),
    };
  });

  afterEach(async () => {
    await rm(root, { recursive: true, force: true });
  });

  it('opens the INIT.md of a project in the settings', async () => {
    // Arrange
    await mkdir(project, { recursive: true });
    await writeFile(join(project, 'INIT.md'), '# Rules');

    // Act
    const path = await openRules(deps, { project });

    // Assert
    expect(path).toBe(join(project, 'INIT.md'));
    expect(opened).toEqual([join(project, 'INIT.md')]);
  });

  it('does not create a missing INIT.md', async () => {
    // Act
    const path = await openRules(deps, { project: null });

    // Assert
    expect(path).toBeNull();
    expect(opened).toEqual([]);
  });

  it('refuses a folder that is not a project in the settings', async () => {
    // Act
    const rules = await openRules(deps, { project: '/etc' });
    const skills = await openSkills(deps, { project: '/etc' });
    const malformed = await openSkills(deps, '/etc');

    // Assert
    expect([rules, skills, malformed]).toEqual([null, null, null]);
    expect(opened).toEqual([]);
  });

  it('creates and opens the global skills folder', async () => {
    // Act
    const path = await openSkills(deps, { project: null });

    // Assert
    expect(path).toBe(join(home, 'skills'));
    expect((await stat(join(home, 'skills'))).isDirectory()).toBe(true);
    expect(opened).toEqual([join(home, 'skills')]);
  });

  it('reports a folder the system could not open', async () => {
    // Arrange
    deps.openPath = () => Promise.resolve('no application');

    // Act
    const path = await openSkills(deps, { project });

    // Assert
    expect(path).toBeNull();
  });
});
