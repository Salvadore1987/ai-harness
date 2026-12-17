import { isValidElement, memo, type ReactNode } from 'react';
import ReactMarkdown, { type Components } from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { CodeBlock } from './CodeBlock';

interface MarkdownProps {
  text: string;
  /** The text is still streaming. */
  live: boolean;
}

interface CodeProps {
  className?: string;
  children?: ReactNode;
}

function components(live: boolean): Components {
  return {
    // Fenced blocks arrive as <pre><code class="language-x">; inline code stays <code>.
    pre({ children }) {
      if (!isValidElement<CodeProps>(children)) {
        return <pre>{children}</pre>;
      }
      const language = /language-(\S+)/.exec(children.props.className ?? '')?.[1] ?? '';
      const code = textOf(children.props.children).replace(/\n$/, '');
      return <CodeBlock code={code} language={language} live={live} />;
    },
    a({ href, children }) {
      // Opens in the system browser (setWindowOpenHandler).
      return (
        <a href={href} target="_blank" rel="noreferrer">
          {children}
        </a>
      );
    },
    table({ children }) {
      return (
        <div className="thin-scroll my-3 overflow-x-auto">
          <table>{children}</table>
        </div>
      );
    },
  };
}

const PLUGINS = [remarkGfm];
const LIVE = components(true);
const DONE = components(false);

/** Assistant text: GitHub-flavoured markdown, no raw HTML. */
export const Markdown = memo(function Markdown({ text, live }: MarkdownProps) {
  return (
    <div className="markdown">
      <ReactMarkdown remarkPlugins={PLUGINS} components={live ? LIVE : DONE}>
        {text}
      </ReactMarkdown>
    </div>
  );
});

function textOf(node: ReactNode): string {
  if (typeof node === 'string' || typeof node === 'number') {
    return String(node);
  }
  if (Array.isArray(node)) {
    return node.map(textOf).join('');
  }
  return '';
}
