import { join, resolve } from 'node:path';
import type { BinarySource } from '../shared/api';

export interface BinaryContext {
  /** Path from the settings window, if any. */
  configured: string | null;
  env: NodeJS.ProcessEnv;
  packaged: boolean;
  /** `process.resourcesPath` of the packaged app. */
  resourcesPath: string;
  /** `app.getAppPath()`: the harness-desktop folder in dev. */
  appPath: string;
}

/**
 * The harness binary to run: the settings, then `HARNESS_BIN`, then the one bundled into the app,
 * and `../bin/harness` of the repository in dev.
 */
export function resolveBinary(context: BinaryContext): { path: string; source: BinarySource } {
  if (context.configured !== null && context.configured !== '') {
    return { path: resolve(context.configured), source: 'settings' };
  }
  const fromEnv = context.env['HARNESS_BIN'];
  if (fromEnv !== undefined && fromEnv !== '') {
    return { path: resolve(fromEnv), source: 'env' };
  }
  if (context.packaged) {
    return { path: join(context.resourcesPath, 'bin', 'harness'), source: 'bundled' };
  }
  return { path: resolve(context.appPath, '..', 'bin', 'harness'), source: 'dev' };
}
