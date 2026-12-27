import { open, readdir, readFile, realpath, stat } from 'node:fs/promises';
import { isAbsolute, relative, resolve, sep } from 'node:path';
import {
  ATTACH_LIMIT,
  PREVIEW_LIMIT,
  type FileEntry,
  type FilePreview,
  type FilePreviewProblem,
  type PickedFiles,
} from '../shared/api';
import type { KnowledgeCollection } from '../shared/protocol';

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

/** Splits files chosen for a chat into the ones the harness can attach and the rest. */
export async function attachable(files: readonly string[]): Promise<PickedFiles> {
  const picked: PickedFiles = { files: [], skipped: [] };
  for (const file of files) {
    ((await isSmallText(file)) ? picked.files : picked.skipped).push(file);
  }
  return picked;
}

async function isSmallText(file: string): Promise<boolean> {
  try {
    const info = await stat(file);
    if (!info.isFile() || info.size > ATTACH_LIMIT) {
      return false;
    }
    const content = new TextDecoder('utf-8', { fatal: true }).decode(await readFile(file));
    return !content.includes('\0');
  } catch {
    return false;
  }
}

/**
 * Absolute path of a file inside the project `root` after symlinks, for the preview and Finder.
 * `path` is relative to the project or absolute, as the file tools report it.
 */
export async function resolveProjectFile(
  root: string,
  path: string,
): Promise<{ file: string } | { problem: FilePreviewProblem }> {
  if (!isAbsolute(root) || path.trim() === '') {
    return { problem: 'missing' };
  }
  let file: string;
  let realRoot: string;
  try {
    realRoot = await realpath(root);
    file = await realpath(resolve(root, path));
  } catch {
    return { problem: 'missing' };
  }
  if (!inside(realRoot, file)) {
    return { problem: 'outside' };
  }
  return { file };
}

/** The folder or file of the knowledge base that holds an absolute path; `null` for none. */
export function knowledgeSourceOf(
  collections: readonly KnowledgeCollection[],
  path: string,
): string | null {
  const locations = collections
    .flatMap((collection) => collection.sources)
    .filter((source) => source.kind === 'folder' || source.kind === 'file')
    .map((source) => source.location);
  return isAbsolute(path)
    ? (locations.find((location) => inside(location, resolve(path))) ?? null)
    : null;
}

/**
 * Text of a project file for the right panel: at most `PREVIEW_LIMIT` bytes, UTF-8. A NUL byte
 * in the first block marks a binary file, which is not shown.
 */
export async function readProjectFile(root: string, path: string): Promise<FilePreview> {
  const resolved = await resolveProjectFile(root, path);
  if ('problem' in resolved) {
    return { ok: false, problem: resolved.problem };
  }
  try {
    const info = await stat(resolved.file);
    if (info.isDirectory()) {
      return { ok: false, problem: 'directory' };
    }
    const handle = await open(resolved.file, 'r');
    try {
      const buffer = Buffer.alloc(Math.min(info.size, PREVIEW_LIMIT));
      const { bytesRead } = await handle.read(buffer, 0, buffer.length, 0);
      const bytes = buffer.subarray(0, bytesRead);
      if (bytes.subarray(0, 8192).includes(0)) {
        return { ok: false, problem: 'binary' };
      }
      return {
        ok: true,
        file: resolved.file,
        content: bytes.toString('utf-8'),
        size: info.size,
        truncated: info.size > bytesRead,
      };
    } finally {
      await handle.close();
    }
  } catch {
    return { ok: false, problem: 'unreadable' };
  }
}

function inside(root: string, path: string): boolean {
  return path === root || path.startsWith(root.endsWith(sep) ? root : root + sep);
}
