import { useEffect, useRef, useState } from 'react';
import type { ThemedToken } from 'shiki/core';
import type { PrintDocument } from '@shared/export';
import { PRINT_THEME, highlight } from '../lib/highlight';
import { codeKey } from './code-key';
import { PrintDocumentView } from './PrintDocumentView';

/** Highlights every code block once, then tells main the page can be printed. */
export function PrintPage({ document: printed }: { document: PrintDocument }) {
  const [tokens, setTokens] = useState<ReadonlyMap<string, ThemedToken[][]> | null>(null);
  const blocks = useRef(new Map<string, { code: string; language: string }>());

  useEffect(() => {
    document.title = printed.title;
    const run = { cancelled: false };
    void (async () => {
      const result = new Map<string, ThemedToken[][]>();
      for (const [key, block] of blocks.current) {
        if (block.language === '') {
          continue;
        }
        try {
          const lines = await highlight(block.code, block.language, PRINT_THEME);
          if (lines !== null) {
            result.set(key, lines);
          }
        } catch {
          // An unhighlighted block is still printed.
        }
      }
      if (!run.cancelled) {
        setTokens(result);
      }
    })();
    return () => {
      run.cancelled = true;
    };
  }, [printed]);

  useEffect(() => {
    if (tokens !== null) {
      // Two frames: the highlighted blocks are laid out before main prints.
      requestAnimationFrame(() => requestAnimationFrame(() => window.harnessPrint.ready()));
    }
  }, [tokens]);

  return (
    <PrintDocumentView
      markdown={printed.markdown}
      tokens={tokens ?? new Map()}
      onCode={(code, language) => blocks.current.set(codeKey(code, language), { code, language })}
    />
  );
}
