import { describe, expect, it } from 'vitest';
import { locateClaude, type RunProgram } from './claude-code';

const VERSION = '2.1.353 (Claude Code)\n';

/** `claude --version` answers, the login shell prints rc noise before the path. */
function runner(loginShellOutput = ''): { run: RunProgram; calls: string[][] } {
  const calls: string[][] = [];
  const run: RunProgram = (file, args) => {
    calls.push([file, ...args]);
    if (args[0] === '--version') {
      return Promise.resolve(VERSION);
    }
    return Promise.resolve(loginShellOutput);
  };
  return { run, calls };
}

function executables(...paths: string[]): (path: string) => Promise<boolean> {
  return (path) => Promise.resolve(paths.includes(path));
}

describe('locateClaude', () => {
  it('checks a configured path with ~/ and asks its version', async () => {
    // Arrange
    const { run, calls } = runner();

    // Act
    const lookup = await locateClaude(' ~/bin/claude ', {
      env: { PATH: '/usr/bin' },
      home: '/home/user',
      loginShell: true,
      run,
      isExecutable: executables('/home/user/bin/claude'),
    });

    // Assert
    expect(lookup).toEqual({
      found: true,
      path: '/home/user/bin/claude',
      source: 'configured',
      version: '2.1.353 (Claude Code)',
    });
    expect(calls).toEqual([['/home/user/bin/claude', '--version']]);
  });

  it('refuses a configured path that is not an executable file', async () => {
    // Act
    const lookup = await locateClaude('/nowhere/claude', {
      env: {},
      home: '/home/user',
      loginShell: true,
      run: runner().run,
      isExecutable: executables(),
    });

    // Assert
    expect(lookup).toEqual({
      found: false,
      error: 'Файл /nowhere/claude не найден или не исполняемый',
    });
  });

  it('looks in PATH, then in the login shell', async () => {
    // Arrange
    const inPath = runner();
    const inShell = runner('Welcome!\n/opt/claude/bin/claude\n');

    // Act
    const fromPath = await locateClaude(null, {
      env: { PATH: '/usr/bin:/usr/local/bin' },
      home: '/home/user',
      loginShell: true,
      run: inPath.run,
      isExecutable: executables('/usr/local/bin/claude'),
    });
    const fromShell = await locateClaude('', {
      env: { PATH: '/usr/bin', SHELL: '/bin/zsh' },
      home: '/home/user',
      loginShell: true,
      run: inShell.run,
      isExecutable: executables('/opt/claude/bin/claude'),
    });

    // Assert
    expect(fromPath).toMatchObject({ found: true, path: '/usr/local/bin/claude', source: 'path' });
    expect(fromShell).toMatchObject({
      found: true,
      path: '/opt/claude/bin/claude',
      source: 'login-shell',
    });
    expect(inShell.calls[0]).toEqual(['/bin/zsh', '-l', '-c', 'command -v claude']);
  });

  it('reports a missing claude and a version that fails', async () => {
    // Arrange
    const failing: RunProgram = () => Promise.reject(new Error('Not logged in'));

    // Act
    const missing = await locateClaude(null, {
      env: { PATH: '/usr/bin' },
      home: '/home/user',
      loginShell: false,
      run: runner().run,
      isExecutable: executables(),
    });
    const broken = await locateClaude('/usr/bin/claude', {
      env: {},
      home: '/home/user',
      loginShell: false,
      run: failing,
      isExecutable: executables('/usr/bin/claude'),
    });

    // Assert
    expect(missing).toEqual({
      found: false,
      error: 'claude не найден в PATH: установите Claude Code или укажите путь',
    });
    expect(broken).toEqual({
      found: false,
      error: '/usr/bin/claude --version не выполнился: Not logged in',
    });
  });
});
