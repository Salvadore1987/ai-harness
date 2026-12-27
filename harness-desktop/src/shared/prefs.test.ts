import { describe, expect, it } from 'vitest';
import {
  LEFT_WIDTH,
  RIGHT_WIDTH,
  clampWidth,
  defaultPrefs,
  defaultSettings,
  normalizePrefs,
  normalizeSettings,
  projectName,
} from './prefs';

describe('normalizePrefs', () => {
  it('keeps the agents list of the sidebar collapsed, and open for settings without the field', () => {
    // Act
    const collapsed = normalizePrefs({ agentsCollapsed: true });
    const old = normalizePrefs({ version: 1 });

    // Assert
    expect([collapsed.agentsCollapsed, old.agentsCollapsed]).toEqual([true, false]);
  });

  it('keeps the memory and knowledge switches and turns them on for settings written before they existed', () => {
    // Act
    const off = normalizePrefs({ memoryEnabled: false, knowledgeEnabled: false });
    const old = normalizePrefs({ version: 1, projects: [] });
    const broken = normalizePrefs({ memoryEnabled: 'no', knowledgeEnabled: 1 });

    // Assert
    expect(off.memoryEnabled).toBe(false);
    expect(old.memoryEnabled).toBe(true);
    expect(broken.memoryEnabled).toBe(true);
    expect([off, old, broken].map((prefs) => prefs.knowledgeEnabled)).toEqual([false, true, true]);
  });

  it('returns defaults for anything that is not an object', () => {
    // Arrange
    const inputs = [undefined, null, 'x', 42, []];

    // Act
    const results = inputs.map(normalizePrefs);

    // Assert
    for (const result of results) {
      expect(result).toEqual(defaultPrefs());
    }
  });

  it('keeps well-formed entries and drops broken or duplicate ones', () => {
    // Arrange
    const raw = {
      projects: [
        { path: '/work/app', name: 'app' },
        { path: '/work/app', name: 'dup' },
        { path: '/work/lib' },
        { name: 'no path' },
        'junk',
      ],
      activeProject: '/work/lib',
      pinned: [
        { sessionId: 's1', cwd: '/work/app' },
        { sessionId: 's1', cwd: '/work/app' },
        { sessionId: '', cwd: '/work/app' },
      ],
      titles: { s1: '  Мой заголовок ', s2: '   ', s3: 7 },
    };

    // Act
    const prefs = normalizePrefs(raw);

    // Assert
    expect(prefs.projects).toEqual([
      { path: '/work/app', name: 'app' },
      { path: '/work/lib', name: 'lib' },
    ]);
    expect(prefs.activeProject).toBe('/work/lib');
    expect(prefs.pinned).toEqual([{ sessionId: 's1', cwd: '/work/app' }]);
    expect(prefs.titles).toEqual({ s1: 'Мой заголовок' });
  });

  it('forgets an active project that is not in the list', () => {
    // Arrange
    const raw = { projects: [{ path: '/a' }], activeProject: '/gone' };

    // Act
    const prefs = normalizePrefs(raw);

    // Assert
    expect(prefs.activeProject).toBeNull();
  });

  it('keeps expanded projects that are in the list, once each', () => {
    // Arrange
    const raw = {
      projects: [{ path: '/a' }, { path: '/b' }, { path: '/c' }],
      activeProject: '/a',
      expandedProjects: ['/c', '/gone', '/b', '/c', 7, ''],
    };

    // Act
    const prefs = normalizePrefs(raw);

    // Assert
    expect(prefs.expandedProjects).toEqual(['/c', '/b']);
  });

  it('keeps an empty list of expanded projects even with an active project', () => {
    // Arrange
    const raw = { projects: [{ path: '/a' }], activeProject: '/a', expandedProjects: [] };

    // Act
    const prefs = normalizePrefs(raw);

    // Assert
    expect(prefs.expandedProjects).toEqual([]);
  });

  it('expands the active project of settings written before the field existed', () => {
    // Arrange
    const withProject = { projects: [{ path: '/a' }, { path: '/b' }], activeProject: '/b' };
    const withoutProject = { projects: [{ path: '/a' }], activeProject: null };

    // Act
    const migrated = [normalizePrefs(withProject), normalizePrefs(withoutProject)];

    // Assert
    expect(migrated.map((prefs) => prefs.expandedProjects)).toEqual([['/b'], []]);
  });

  it('clamps column widths into their bounds', () => {
    // Arrange
    const raw = { layout: { leftWidth: 10, rightWidth: 9999, rightVisible: false } };

    // Act
    const prefs = normalizePrefs(raw);

    // Assert
    expect(prefs.layout).toEqual({
      leftWidth: LEFT_WIDTH.min,
      rightWidth: RIGHT_WIDTH.max,
      rightVisible: false,
      leftVisible: true,
    });
  });
});

describe('clampWidth', () => {
  it('rounds and clamps, and treats NaN as the minimum', () => {
    // Arrange
    const bounds = { min: 200, max: 400 };

    // Act
    const values = [
      clampWidth(250.6, bounds),
      clampWidth(Number.NaN, bounds),
      clampWidth(500, bounds),
    ];

    // Assert
    expect(values).toEqual([251, 200, 400]);
  });
});

describe('projectName', () => {
  it('takes the last path segment, ignoring a trailing slash', () => {
    // Arrange
    const paths = ['/Users/me/dev/harness', '/Users/me/dev/harness/', 'C:\\work\\app', '/'];

    // Act
    const names = paths.map(projectName);

    // Assert
    expect(names).toEqual(['harness', 'harness', 'app', '/']);
  });
});

describe('normalizeSettings', () => {
  it('keeps an absolute binary, a known provider, its model and the switches', () => {
    // Arrange
    const raw = {
      harnessBinary: ' /opt/harness/bin/harness ',
      startupProvider: 'anthropic',
      defaultModel: ' claude-sonnet ',
      showThinking: false,
      agentAutostart: true,
      agentParallel: 16,
      theme: 'light',
    };

    // Act
    const settings = normalizeSettings(raw);

    // Assert
    expect(settings).toEqual({
      harnessBinary: '/opt/harness/bin/harness',
      startupProvider: 'anthropic',
      defaultModel: 'claude-sonnet',
      showThinking: false,
      agentAutostart: true,
      agentParallel: 16,
      theme: 'dark',
    });
  });

  it('drops a relative binary path, a provider id the harness would refuse and its model', () => {
    // Arrange
    const raw = {
      harnessBinary: 'bin/harness',
      startupProvider: 'Open AI!',
      defaultModel: 'llama3',
      showThinking: 'no',
      agentAutostart: 'yes',
      agentParallel: 17,
    };

    // Act
    const settings = normalizeSettings(raw);

    // Assert
    expect(settings).toEqual(defaultSettings());
  });

  it('is read as part of the prefs', () => {
    // Arrange
    const raw = { settings: { startupProvider: 'ollama' } };

    // Act
    const prefs = normalizePrefs(raw);

    // Assert
    expect(prefs.settings.startupProvider).toBe('ollama');
  });
});
