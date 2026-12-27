import type { ContextSection, ContextSectionKind } from '@shared/protocol';

const numbers = new Intl.NumberFormat('ru-RU');
const plural = new Intl.PluralRules('ru-RU');

/** `203 токена`, `14 400 токенов`. */
export function tokens(count: number): string {
  const form = plural.select(count);
  const word = form === 'one' ? 'токен' : form === 'few' ? 'токена' : 'токенов';
  return `${numbers.format(count)} ${word}`;
}

export function sectionTokens(
  sections: readonly ContextSection[],
  kind: ContextSectionKind,
): number {
  return sections.find((section) => section.kind === kind)?.tokens ?? 0;
}

/**
 * Widths of the sections on the bar of the whole budget, in percent; together they take
 * `percent`. The engine may count the context differently, so sections only share that total.
 */
export function barShares(
  sections: readonly ContextSection[],
  percent: number,
): { kind: ContextSectionKind; width: number }[] {
  const total = sections.reduce((sum, section) => sum + section.tokens, 0);
  return sections
    .filter((section) => section.tokens > 0)
    .map(({ kind, tokens: count }) => ({ kind, width: (count / total) * percent }));
}
