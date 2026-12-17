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

let highlighter: Promise<HighlighterCore> | null = null;

function getHighlighter(): Promise<HighlighterCore> {
  highlighter ??= createHighlighterCore({
    themes: [bundledThemes[HIGHLIGHT_THEME]()],
    langs: [],
    engine: createJavaScriptRegexEngine({ forgiving: true }),
  });
  return highlighter;
}

/** Tokens of `code` in `language` (id or alias), or `null` for an unknown language. */
export async function highlight(code: string, language: string): Promise<ThemedToken[][] | null> {
  const wanted = language.toLowerCase();
  const info = bundledLanguagesInfo.find(
    (item) => item.id === wanted || (item.aliases ?? []).includes(wanted),
  );
  if (info === undefined) {
    return null;
  }
  const instance = await getHighlighter();
  if (!instance.getLoadedLanguages().includes(info.id)) {
    await instance.loadLanguage(info.import());
  }
  return instance.codeToTokensBase(code, { lang: info.id, theme: HIGHLIGHT_THEME });
}
