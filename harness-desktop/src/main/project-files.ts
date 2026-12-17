import { readdir, realpath } from 'node:fs/promises';
import { isAbsolute, relative, resolve, sep } from 'node:path';
import type { FileEntry, PickedFiles } from '../shared/api';

/** At most this many children are listed, so a huge folder cannot flood the menu. */
export const MAX_ENTRIES = 500;

/**
 * Children of `path` inside the project `root`, folders first, then by name. Like the REPL's
 * `@` completion, the folder must stay inside the project after symlinks are resolved; anything
 * else, or a folder that cannot be read, gives `[]`.
 */
export async function listProjectFolder(root: string, path: string): Promise<FileEntry[]> {
  if (!isAbsolute(root) || isAbsolute(path)) {
    return [];
  }
  try {
    const realRoot = await realpath(root);
    const folder = await realpath(resolve(root, path));
    if (!inside(realRoot, folder)) {
      return [];
    }
    const children = await readdir(folder, { withFileTypes: true });
    return children
      .map((child) => ({
        name: child.name,
        // Symlinks count as files: telling a folder link apart would need a stat per entry.
        directory: child.isDirectory(),
      }))
      .sort((a, b) =>
        a.directory === b.directory
          ? a.name.localeCompare(b.name, 'en')
          : Number(b.directory) - Number(a.directory),
      )
      .slice(0, MAX_ENTRIES);
  } catch {
    return [];
  }
}

/**
 * Splits files chosen in the dialog into `/`-separated paths relative to `root` and the ones a
 * mention cannot carry: outside the project or with whitespace or `@` in the path.
 */
export function relativeToProject(root: string, files: readonly string[]): PickedFiles {
  const picked: PickedFiles = { files: [], skipped: [] };
  for (const file of files) {
    const path = relative(root, file);
    const mentionable =
      path !== '' && !path.startsWith('..') && !isAbsolute(path) && !/[\s@]/.test(path);
    if (mentionable) {
      picked.files.push(path.split(sep).join('/'));
    } else {
      picked.skipped.push(file);
    }
  }
  return picked;
}

function inside(root: string, path: string): boolean {
  return path === root || path.startsWith(root.endsWith(sep) ? root : root + sep);
}
