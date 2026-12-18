import { mkdir } from 'node:fs/promises';
import { join, resolve } from 'node:path';

/**
 * Folder of the chats, sessions without a project: `<HARNESS_HOME>/chats`, as the harness reads
 * `HARNESS_HOME` (`~/.harness` when unset). The harness lists sessions by their exact `cwd`, so
 * this folder gives the chats a list of their own. A relative `HARNESS_HOME` is taken from `home`,
 * the working folder main starts the harness in.
 */
export function chatsDirectory(env: NodeJS.ProcessEnv, home: string): string {
  return join(harnessHome(env, home), 'chats');
}

/** `HARNESS_HOME` as the harness reads it: `~/.harness` when unset, relative to `home`. */
export function harnessHome(env: NodeJS.ProcessEnv, home: string): string {
  const configured = env['HARNESS_HOME'];
  return configured !== undefined && configured.trim() !== ''
    ? resolve(home, configured.trim())
    : join(home, '.harness');
}

/** Creates the folder of the chats if it is missing; returns its path. */
export async function ensureChatsDirectory(path: string): Promise<string> {
  await mkdir(path, { recursive: true });
  return path;
}
