import { isValidElement, type ReactNode } from 'react';
import ReactMarkdown, { type Components, type Options } from 'react-markdown';
import remarkGfm from 'remark-gfm';
import type { ThemedToken } from 'shiki/core';
import { remarkDetails } from '../lib/details';
import { codeKey } from './code-key';

interface PrintDocumentViewProps {
  markdown: string;
  /** Highlighted code blocks by `codeKey`; a block without tokens is printed plain. */
  tokens: ReadonlyMap<string, ThemedToken[][]>;
  /** Called for every fenced code block while rendering, to highlight it. */
  onCode?: (code: string, language: string) => void;
}

interface CodeProps {
  className?: string;
  children?: ReactNode;
}

const PLUGINS: Options['remarkPlugins'] = [remarkGfm, [remarkDetails, { open: true }]];

/**
 * The exported session as printed: GitHub-flavoured Markdown on a light page, `<details>` open,
 * no other raw HTML and no scripts (react-markdown escapes HTML and drops `javascript:` links).
 */
export function PrintDocumentView({ markdown, tokens, onCode }: PrintDocumentViewProps) {
  const components: Components = {
    pre({ children }) {
      if (!isValidElement<CodeProps>(children)) {
        return <pre>{children}</pre>;
      }
      const language = /language-(\S+)/.exec(children.props.className ?? '')?.[1] ?? '';
      const code = textOf(children.props.children).replace(/\n$/, '');
      onCode?.(code, language);
      const lines = tokens.get(codeKey(code, language));
      return (
        <pre data-language={language === '' ? undefined : language}>
          <code>
            {lines === undefined
              ? code
              : lines.map((line, index) => (
                  // Lines and tokens have no identity besides their position.
                  <span key={index}>
                    {line.map((token, column) => (
                      <span key={column} style={{ color: token.color }}>
                        {token.content}
                      </span>
                    ))}
                    {index < lines.length - 1 && '\n'}
                  </span>
                ))}
          </code>
        </pre>
      );
    },
  };
  return (
    <article className="print-document">
      <ReactMarkdown remarkPlugins={PLUGINS} components={components}>
        {markdown}
      </ReactMarkdown>
    </article>
  );
}

function textOf(node: ReactNode): string {
  if (typeof node === 'string' || typeof node === 'number') {
    return String(node);
  }
  if (Array.isArray(node)) {
    return node.map(textOf).join('');
  }
  return '';
}
