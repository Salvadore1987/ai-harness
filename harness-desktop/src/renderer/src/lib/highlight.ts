import { createHighlighterCore, type HighlighterCore, type ThemedToken } from 'shiki/core';
import { createJavaScriptRegexEngine } from 'shiki/engine/javascript';
import { bundledLanguagesInfo } from 'shiki/langs';
import { bundledThemes } from 'shiki/themes';

/**
 * Syntax highlighting with Shiki. Loaded lazily by code blocks, so the bundle of grammars stays
 * out of the first chunk. The JavaScript regex engine needs no WebAssembly, which the CSP
 * (`script-src 'self'`) would block; `forgiving` skips patterns it cannot translate.
 */

export const HIGHLIGHT_THEME = 'github-dark';

export type HighlightTheme = typeof HIGHLIGHT_THEME | typeof PRINT_THEME;

/** Light theme of the PDF export. */
export const PRINT_THEME = 'github-light';

const highlighters = new Map<HighlightTheme, Promise<HighlighterCore>>();

function getHighlighter(theme: HighlightTheme): Promise<HighlighterCore> {
  let highlighter = highlighters.get(theme);
  if (highlighter === undefined) {
    highlighter = createHighlighterCore({
      themes: [bundledThemes[theme]()],
      langs: [],
      engine: createJavaScriptRegexEngine({ forgiving: true }),
    });
    highlighters.set(theme, highlighter);
  }
  return highlighter;
}

/** Tokens of `code` in `language` (id or alias), or `null` for an unknown language. */
export async function highlight(
  code: string,
  language: string,
  theme: HighlightTheme = HIGHLIGHT_THEME,
): Promise<ThemedToken[][] | null> {
  const wanted = language.toLowerCase();
  const info = bundledLanguagesInfo.find(
    (item) => item.id === wanted || (item.aliases ?? []).includes(wanted),
  );
  if (info === undefined) {
    return null;
  }
  const instance = await getHighlighter(theme);
  if (!instance.getLoadedLanguages().includes(info.id)) {
    await instance.loadLanguage(info.import());
  }
  return instance.codeToTokensBase(code, { lang: info.id, theme });
}
