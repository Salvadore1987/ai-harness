/**
 * The exported Markdown folds reasoning and compaction summaries into `<details>` blocks. Raw
 * HTML stays escaped in the app and in the print page, so this remark plugin turns only these
 * blocks into elements: `<details><summary>label</summary>` … `</details>` around Markdown.
 * The label becomes text; any other HTML is left to be escaped.
 */

interface MarkdownNode {
  type: string;
  value?: string;
  children?: MarkdownNode[];
  data?: { hName?: string; hProperties?: Record<string, unknown> };
}

const OPEN = /^<details>\s*<summary>([^<]*)<\/summary>\s*$/;
const CLOSE = /^<\/details>\s*$/;

export interface DetailsOptions {
  /** Shows the blocks open: a printed page cannot unfold them. */
  open?: boolean;
}

export function remarkDetails(options: DetailsOptions = {}) {
  return (tree: MarkdownNode) => {
    fold(tree, options.open ?? false);
  };
}

function fold(parent: MarkdownNode, open: boolean): void {
  if (parent.children === undefined) {
    return;
  }
  const result: MarkdownNode[] = [];
  const stack: MarkdownNode[] = [];
  const target = () => stack.at(-1)?.children ?? result;
  for (const child of parent.children) {
    const html = child.type === 'html' ? (child.value ?? '') : null;
    const label = html === null ? null : (OPEN.exec(html)?.[1] ?? null);
    if (label !== null) {
      const details: MarkdownNode = {
        type: 'details',
        data: { hName: 'details', hProperties: open ? { open: true } : {} },
        children: [
          {
            type: 'summary',
            data: { hName: 'summary' },
            children: [{ type: 'text', value: label }],
          },
        ],
      };
      target().push(details);
      stack.push(details);
    } else if (html !== null && stack.length > 0 && CLOSE.test(html)) {
      stack.pop();
    } else {
      fold(child, open);
      target().push(child);
    }
  }
  parent.children = result;
}
