import { execFile } from 'node:child_process';

const START = '__HARNESS_ENV_START__';
const END = '__HARNESS_ENV_END__';

/**
 * Environment of the user's login shell. A macOS GUI app does not read `.zshrc`, and that is
 * where `ANTHROPIC_API_KEY` and `HARNESS_*` usually live. The shell runs Electron itself as
 * Node to print the environment as JSON between markers, so rc-file output is ignored.
 * Falls back to `fallback` when the shell fails or times out.
 */
export async function loginShellEnv(
  fallback: NodeJS.ProcessEnv,
  options: { shell?: string; timeoutMs?: number; nodePath?: string } = {},
): Promise<NodeJS.ProcessEnv> {
  if (process.platform === 'win32') {
    return fallback;
  }
  const shell = options.shell ?? fallback['SHELL'] ?? '/bin/zsh';
  const nodePath = options.nodePath ?? process.execPath;
  const script = `process.stdout.write('${START}' + JSON.stringify(process.env) + '${END}')`;
  const command = `${quote(nodePath)} -e ${quote(script)}`;
  try {
    const stdout = await new Promise<string>((resolve, reject) => {
      execFile(
        shell,
        ['-ilc', command],
        {
          env: { ...fallback, ELECTRON_RUN_AS_NODE: '1' },
          timeout: options.timeoutMs ?? 5_000,
          maxBuffer: 4 * 1024 * 1024,
        },
        (error, out) => {
          if (error === null) {
            resolve(out);
          } else {
            reject(new Error(error.message, { cause: error }));
          }
        },
      );
    });
    const env = parseMarkedEnv(stdout);
    if (env === null) {
      return fallback;
    }
    delete env['ELECTRON_RUN_AS_NODE'];
    return { ...fallback, ...env };
  } catch {
    return fallback;
  }
}

/** Extracts the JSON environment printed between the markers, ignoring anything around it. */
export function parseMarkedEnv(output: string): Record<string, string> | null {
  const start = output.indexOf(START);
  const end = output.indexOf(END, start + START.length);
  if (start === -1 || end === -1) {
    return null;
  }
  try {
    const parsed: unknown = JSON.parse(output.slice(start + START.length, end));
    if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
      return null;
    }
    const env: Record<string, string> = {};
    for (const [key, value] of Object.entries(parsed)) {
      if (typeof value === 'string') {
        env[key] = value;
      }
    }
    return env;
  } catch {
    return null;
  }
}

function quote(value: string): string {
  return `'${value.replace(/'/g, `'\\''`)}'`;
}
