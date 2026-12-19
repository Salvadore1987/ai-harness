import { execFile } from 'node:child_process';
import { constants } from 'node:fs';
import { access, stat } from 'node:fs/promises';
import { delimiter, isAbsolute, join, resolve } from 'node:path';
import type { ClaudeLookup } from '../shared/api';

/** Runs a program and resolves with its stdout; rejects when it fails or times out. */
export type RunProgram = (
  file: string,
  args: readonly string[],
  env: NodeJS.ProcessEnv,
) => Promise<string>;

export interface ClaudeLookupDeps {
  /** Environment the harness runs with: its `PATH` is searched. */
  env: NodeJS.ProcessEnv;
  /** Home folder for `~/` in a configured path. */
  home: string;
  /** Whether `command -v claude` of the login shell is asked when `PATH` has no `claude`. */
  loginShell: boolean;
  run?: RunProgram;
  isExecutable?: (path: string) => Promise<boolean>;
}

const PROGRAM = 'claude';
const TIMEOUT_MS = 10_000;

/**
 * Finds `claude` the way the harness does (`ClaudeInstallation`): the configured path as it is
 * (with `~/`), otherwise `PATH`, then `command -v claude` of the login shell; and asks its
 * version. The settings form shows the result before the provider is saved.
 */
export async function locateClaude(
  configured: string | null,
  deps: ClaudeLookupDeps,
): Promise<ClaudeLookup> {
  const run = deps.run ?? runProgram;
  const isExecutable = deps.isExecutable ?? executableFile;
  const wanted = configured?.trim() ?? '';
  let path: string | null;
  let source: 'configured' | 'path' | 'login-shell';
  if (wanted !== '') {
    path = expandHome(wanted, deps.home);
    source = 'configured';
    if (!(await isExecutable(path))) {
      return { found: false, error: `Файл ${path} не найден или не исполняемый` };
    }
  } else {
    path = await fromPath(deps.env, isExecutable);
    source = 'path';
    if (path === null && deps.loginShell) {
      path = await fromLoginShell(deps.env, run, isExecutable);
      source = 'login-shell';
    }
    if (path === null) {
      return {
        found: false,
        error: 'claude не найден в PATH: установите Claude Code или укажите путь',
      };
    }
  }
  try {
    const output = await run(path, ['--version'], deps.env);
    const version = output.trim().split('\n')[0]?.trim() ?? '';
    return { found: true, path, source, version };
  } catch (error) {
    return {
      found: false,
      error: `${path} --version не выполнился: ${error instanceof Error ? error.message : String(error)}`,
    };
  }
}

function expandHome(path: string, home: string): string {
  if (path === '~') {
    return home;
  }
  if (path.startsWith('~/')) {
    return join(home, path.slice(2));
  }
  return isAbsolute(path) ? path : resolve(path);
}

async function fromPath(
  env: NodeJS.ProcessEnv,
  isExecutable: (path: string) => Promise<boolean>,
): Promise<string | null> {
  for (const folder of (env['PATH'] ?? '').split(delimiter)) {
    if (folder === '') {
      continue;
    }
    const candidate = join(folder, PROGRAM);
    if (await isExecutable(candidate)) {
      return candidate;
    }
  }
  return null;
}

/** Last line of `command -v claude` of the login shell: rc files may print before it. */
async function fromLoginShell(
  env: NodeJS.ProcessEnv,
  run: RunProgram,
  isExecutable: (path: string) => Promise<boolean>,
): Promise<string | null> {
  if (process.platform === 'win32') {
    return null;
  }
  const shell = env['SHELL'] ?? '/bin/zsh';
  try {
    const output = await run(shell, ['-l', '-c', `command -v ${PROGRAM}`], env);
    const last = output.trim().split('\n').at(-1)?.trim() ?? '';
    return isAbsolute(last) && (await isExecutable(last)) ? last : null;
  } catch {
    return null;
  }
}

async function executableFile(path: string): Promise<boolean> {
  try {
    await access(path, constants.X_OK);
    return (await stat(path)).isFile();
  } catch {
    return false;
  }
}

function runProgram(
  file: string,
  args: readonly string[],
  env: NodeJS.ProcessEnv,
): Promise<string> {
  return new Promise((resolvePromise, reject) => {
    execFile(file, [...args], { env, timeout: TIMEOUT_MS }, (error, stdout, stderr) => {
      if (error === null) {
        resolvePromise(stdout);
      } else {
        const detail = stderr.trim();
        reject(new Error(detail === '' ? error.message : detail, { cause: error }));
      }
    });
  });
}
