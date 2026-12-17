import type { ChatEntry, ToolBlock } from './chat';
import { diffStats } from './tools';

/** What happened to a file during the session, as the latest tool call left it. */
export type OutputKind = 'created' | 'overwritten' | 'edited' | 'answer';

/** A file the agent wrote in this session: a row of the right panel's «Результаты». */
export interface SessionOutput {
  /** Path relative to the project when it lies inside, otherwise as the tool reported it. */
  path: string;
  name: string;
  kind: OutputKind;
  /** Lines of the latest `write_file`; `null` if the file was only edited. */
  lines: number | null;
  /** Lines added and removed by `edit_file` calls since the last full write. */
  added: number;
  removed: number;
  /** Diff of the latest `edit_file` since the last full write. */
  diff: string | null;
  /** How many calls touched the file: the preview reloads when it grows. */
  revision: number;
}

const WRITTEN = /^(Created|Overwrote) .+ \((\d+) lines\)$/;
const SAVED = /^Saved \d+ characters to (.+)$/;

/**
 * Files created or changed by `write_file`, `edit_file` and `save_answer` in the chat, the most
 * recently touched first. Failed calls are skipped.
 */
export function sessionOutputs(entries: readonly ChatEntry[], cwd: string): SessionOutput[] {
  const outputs = new Map<string, SessionOutput>();
  for (const entry of entries) {
    if (entry.kind !== 'assistant') {
      continue;
    }
    for (const block of entry.blocks) {
      if (block.type === 'tool') {
        apply(outputs, block, cwd);
      }
    }
  }
  return [...outputs.values()].reverse();
}

interface Change {
  path: string;
  update: (previous: SessionOutput | undefined) => Partial<SessionOutput>;
}

/** What a successful file tool call did, or `null` for other calls. */
function changeOf(block: ToolBlock): Change | null {
  const result = block.result;
  if (result?.ok !== true) {
    return null;
  }
  const output = result.output.trim();

  if (block.name === 'write_file') {
    const match = WRITTEN.exec(output);
    const path = pathArgument(block.arguments);
    if (match === null || path === null) {
      return null;
    }
    const created = match[1] === 'Created';
    return {
      path,
      update: (previous) => ({
        kind:
          previous?.kind === 'created' || (previous === undefined && created)
            ? 'created'
            : 'overwritten',
        lines: Number(match[2]),
        added: 0,
        removed: 0,
        diff: null,
      }),
    };
  }
  if (block.name === 'edit_file') {
    if (result.diff === null && !output.startsWith('Edited ')) {
      return null;
    }
    const path =
      pathArgument(block.arguments) ??
      (output.startsWith('Edited ') ? output.slice('Edited '.length) : null);
    if (path === null) {
      return null;
    }
    const stats = result.diff === null ? { added: 0, removed: 0 } : diffStats(result.diff);
    return {
      path,
      update: (previous) => ({
        kind: previous === undefined || previous.kind === 'answer' ? 'edited' : previous.kind,
        added: (previous?.added ?? 0) + stats.added,
        removed: (previous?.removed ?? 0) + stats.removed,
        diff: result.diff ?? previous?.diff ?? null,
      }),
    };
  }
  if (block.name === 'save_answer') {
    const path = SAVED.exec(output)?.[1];
    return path === undefined
      ? null
      : {
          path,
          update: () => ({ kind: 'answer', lines: null, added: 0, removed: 0, diff: null }),
        };
  }
  return null;
}

/** The file a successful `write_file`, `edit_file` or `save_answer` call wrote, as listed. */
export function outputPath(block: ToolBlock, cwd: string): string | null {
  const change = changeOf(block);
  return change === null ? null : projectRelative(change.path, cwd);
}

function apply(outputs: Map<string, SessionOutput>, block: ToolBlock, cwd: string): void {
  const change = changeOf(block);
  if (change === null) {
    return;
  }
  const path = projectRelative(change.path, cwd);
  const previous = outputs.get(path);
  // Re-inserted, so the map keeps the order of the latest change.
  outputs.delete(path);
  outputs.set(path, {
    path,
    name: baseName(path),
    kind: 'edited',
    lines: previous?.lines ?? null,
    added: 0,
    removed: 0,
    diff: null,
    ...change.update(previous),
    revision: (previous?.revision ?? 0) + 1,
  });
}

function pathArgument(argumentsJson: string): string | null {
  try {
    const parsed: unknown = JSON.parse(argumentsJson);
    if (typeof parsed === 'object' && parsed !== null) {
      const path = (parsed as Record<string, unknown>)['path'];
      return typeof path === 'string' && path.trim() !== '' ? path.trim() : null;
    }
  } catch {
    // Not JSON: no path.
  }
  return null;
}

/** `/work/app/src/A.java` → `src/A.java` for the project `/work/app`; `./a.md` → `a.md`. */
export function projectRelative(path: string, cwd: string): string {
  const root = cwd.endsWith('/') ? cwd : `${cwd}/`;
  if (path.startsWith(root)) {
    return path.slice(root.length);
  }
  return path.replace(/^(\.\/)+/, '');
}

export function baseName(path: string): string {
  const trimmed = path.replace(/[\\/]+$/, '');
  return trimmed.slice(Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\')) + 1) || path;
}

const SPECIAL_NAMES: Readonly<Record<string, string>> = {
  dockerfile: 'dockerfile',
  makefile: 'make',
};

/** How the preview shows a file: rendered markdown or code in a Shiki language (`''` — plain). */
export function previewFormat(path: string): { markdown: boolean; language: string } {
  const name = baseName(path).toLowerCase();
  const dot = name.lastIndexOf('.');
  const extension = dot > 0 ? name.slice(dot + 1) : '';
  if (extension === 'md' || extension === 'markdown') {
    return { markdown: true, language: 'markdown' };
  }
  return { markdown: false, language: SPECIAL_NAMES[name] ?? extension };
}
