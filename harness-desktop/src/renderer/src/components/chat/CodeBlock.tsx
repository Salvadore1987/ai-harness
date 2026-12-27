import { useEffect, useState } from 'react';
import type { ThemedToken } from 'shiki/core';
import { chat } from '../../store';
import { CopyButton } from './CopyButton';

interface CodeBlockProps {
  code: string;
  language: string;
  /** The block is still streaming: it is highlighted once the turn ends. */
  live: boolean;
}

/** Fenced code: language in the header, copy button, Shiki highlighting. */
export function CodeBlock({ code, language, live }: CodeBlockProps) {
  const tokens = useHighlight(code, language, !live && language !== '');

  return (
    <div className="my-3 overflow-hidden rounded-lg border border-border bg-sidebar">
      <div className="flex h-8 items-center justify-between border-b border-border pr-1 pl-3 text-xs text-muted">
        <span className="font-mono">{language === '' ? 'text' : language}</span>
        <CopyButton
          onCopy={() => chat.getState().copyText(code)}
          label="Копировать код"
          className="size-7 justify-center"
        />
      </div>
      <pre className="thin-scroll overflow-x-auto px-3 py-2.5 font-mono text-[13px] leading-[1.55] text-fg-soft">
        <code>
          {tokens === null
            ? code
            : tokens.map((line, index) => (
                // Lines and tokens have no identity besides their position.
                <span key={index}>
                  {line.map((token, column) => (
                    <span key={column} style={{ color: token.color }}>
                      {token.content}
                    </span>
                  ))}
                  {index < tokens.length - 1 && '\n'}
                </span>
              ))}
        </code>
      </pre>
    </div>
  );
}

/** Highlights asynchronously; `null` until the tokens of exactly this code are ready. */
function useHighlight(code: string, language: string, enabled: boolean): ThemedToken[][] | null {
  const [result, setResult] = useState<{
    code: string;
    language: string;
    tokens: ThemedToken[][] | null;
  } | null>(null);

  useEffect(() => {
    if (!enabled) {
      return;
    }
    let cancelled = false;
    void import('../../lib/highlight')
      .then(({ highlight }) => highlight(code, language))
      .then(
        (tokens) => {
          if (!cancelled) {
            setResult({ code, language, tokens });
          }
        },
        () => undefined,
      );
    return () => {
      cancelled = true;
    };
  }, [code, language, enabled]);

  return enabled && result !== null && result.code === code && result.language === language
    ? result.tokens
    : null;
}
