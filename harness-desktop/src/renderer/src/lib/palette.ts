export interface PaletteEntry {
  id: string;
  group: 'Команды' | 'Skills' | 'Проекты' | 'Сессии';
  label: string;
  /** Right-hand hint: a shortcut, a slash command, a date or where a skill comes from. */
  hint?: string;
  /** Second line under the label, e.g. the description of a skill. */
  detail?: string;
  /** Extra words that match but are not shown, e.g. the slash command name. */
  keywords?: string;
  run: () => void;
}

const GROUP_ORDER: readonly PaletteEntry['group'][] = ['Команды', 'Skills', 'Проекты', 'Сессии'];

/**
 * Entries whose label or keywords contain every word of the query, case- and `ё`-insensitive.
 * Within a group, entries whose label starts with the query come first; otherwise the given
 * order stays (sessions are already newest first).
 */
export function filterPalette(entries: readonly PaletteEntry[], query: string): PaletteEntry[] {
  const words = normalize(query).split(/\s+/).filter(Boolean);
  const matched = entries
    .map((entry, index) => ({
      entry,
      index,
      text: normalize(`${entry.label} ${entry.detail ?? ''} ${entry.keywords ?? ''}`),
    }))
    .filter(({ text }) => words.every((word) => text.includes(word)));
  const head = words.join(' ');
  return matched
    .sort((a, b) => {
      const group = GROUP_ORDER.indexOf(a.entry.group) - GROUP_ORDER.indexOf(b.entry.group);
      if (group !== 0) {
        return group;
      }
      const prefix =
        Number(normalize(b.entry.label).startsWith(head)) -
        Number(normalize(a.entry.label).startsWith(head));
      return prefix !== 0 ? prefix : a.index - b.index;
    })
    .map(({ entry }) => entry);
}

function normalize(text: string): string {
  return text.toLowerCase().replace(/ё/g, 'е').trim();
}
