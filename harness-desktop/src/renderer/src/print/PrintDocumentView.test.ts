import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { describe, expect, it } from 'vitest';
import { codeKey } from './code-key';
import { PrintDocumentView } from './PrintDocumentView';

function render(markdown: string, tokens = new Map()): string {
  return renderToStaticMarkup(createElement(PrintDocumentView, { markdown, tokens }));
}

describe('PrintDocumentView', () => {
  it('prints HTML of the content as text: no scripts, handlers or javascript links', () => {
    // Arrange
    const markdown = [
      '<script>window.harnessPrint.ready()</script>',
      '',
      '<img src="x" onerror="alert(1)">',
      '',
      '[ссылка](javascript:alert(1)) <iframe src="https://example.com"></iframe>',
    ].join('\n');

    // Act
    const html = render(markdown);

    // Assert
    expect(html).not.toMatch(/<script|<img|<iframe/);
    expect(html).not.toContain('javascript:');
    expect(html).toContain('&lt;script&gt;');
    expect(html).toContain('onerror=&quot;alert(1)&quot;');
  });

  it('prints the folded blocks of the export open with their label', () => {
    // Arrange
    const markdown =
      '<details>\n<summary>Размышления</summary>\n\nДумаю **вслух**\n\n</details>\n\nОтвет';

    // Act
    const html = render(markdown);

    // Assert
    expect(html).toContain(
      '<details open=""><summary>Размышления</summary><p>Думаю <strong>вслух</strong></p></details>',
    );
    expect(html).toContain('<p>Ответ</p>');
  });

  it('keeps a label with markup as text', () => {
    // Act
    const html = render('<details>\n<summary>&lt;b&gt;</summary>\n\nx\n\n</details>');

    // Assert
    expect(html).toContain('<summary>&amp;lt;b&amp;gt;</summary>');
  });

  it('colours a highlighted code block and leaves an unknown one plain', () => {
    // Arrange
    const tokens = new Map([
      [codeKey('let a', 'js'), [[{ content: 'let a', color: '#cf222e', offset: 0 }]]],
    ]);

    // Act
    const html = render('```js\nlet a\n```\n\n```\nplain\n```', tokens);

    // Assert
    expect(html).toContain(
      '<pre data-language="js"><code><span><span style="color:#cf222e">let a</span></span></code></pre>',
    );
    expect(html).toContain('<pre><code>plain</code></pre>');
  });
});
