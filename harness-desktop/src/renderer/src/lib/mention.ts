import type { FileEntry } from '@shared/api';

/** The `@path` being typed at the caret. */
export interface MentionQuery {
  /** Index of the `@`. */
  start: number;
  /** Index right after the typed path (the caret). */
  end: number;
  /** Folder part, `''` or ending with `/`, e.g. `src/main/`. */
  parent: string;
  /** Name part after the last `/`. */
  prefix: string;
}

// Same rule as FileMentionExpander: `@` not glued to a word or another `@`, no spaces in the path.
const MENTION_AT_CARET = /(?<![\w@])@([^\s@]*)$/u;

/** The mention the caret is in, or `null`. */
export function mentionAt(text: string, caret: number): MentionQuery | null {
  const match = MENTION_AT_CARET.exec(text.slice(0, caret));
  if (match === null) {
    return null;
  }
  const typed = match[1] ?? '';
  const slash = typed.lastIndexOf('/');
  return {
    start: caret - typed.length - 1,
    end: caret,
    parent: typed.slice(0, slash + 1),
    prefix: typed.slice(slash + 1),
  };
}

/**
 * Entries whose name starts with the prefix, case-insensitive. Hidden ones only when the prefix
 * starts with `.`, as in the REPL; names a mention cannot carry (spaces, `@`) are left out.
 */
export function matchEntries(entries: readonly FileEntry[], prefix: string): FileEntry[] {
  const lower = prefix.toLowerCase();
  return entries.filter(
    (entry) =>
      entry.name.toLowerCase().startsWith(lower) &&
      (prefix.startsWith('.') || !entry.name.startsWith('.')) &&
      !/[\s@]/u.test(entry.name),
  );
}

export interface TextEdit {
  text: string;
  caret: number;
}

/**
 * Puts the chosen entry in place of the typed mention. A folder keeps the menu open (`@src/`),
 * a file ends the mention with a space.
 */
export function completeMention(text: string, query: MentionQuery, entry: FileEntry): TextEdit {
  const value = `@${query.parent}${entry.name}${entry.directory ? '/' : ''}`;
  const after = text.slice(query.end);
  const tail = entry.directory || after.startsWith(' ') ? '' : ' ';
  const head = text.slice(0, query.start) + value + tail;
  return { text: head + after, caret: head.length };
}

/** Inserts `@path` mentions at the caret, separated from the text around by spaces. */
export function insertMentions(text: string, caret: number, paths: readonly string[]): TextEdit {
  if (paths.length === 0) {
    return { text, caret };
  }
  const before = text.slice(0, caret);
  const after = text.slice(caret);
  const lead = before === '' || /\s$/u.test(before) ? '' : ' ';
  const head = `${before}${lead}${paths.map((path) => `@${path}`).join(' ')} `;
  return { text: head + after.replace(/^ /u, ''), caret: head.length };
}
