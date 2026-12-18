import { describe, expect, it } from 'vitest';
import type { PrintToPDFOptions } from 'electron';
import type { ExportFileRequest } from '../shared/export';
import { PDF_OPTIONS, exportFile, type ExportDeps } from './export';

const REQUEST: ExportFileRequest = {
  markdown: '# Ревью\n\nТекст',
  title: 'Ревью',
  defaultPath: '/work/app/Ревью.md',
};

/** Records the dialog, the writes and the printing; `chosen` is what the dialog returns. */
class Fixture implements ExportDeps {
  chosen: string | null = '/out/review';
  readonly dialogs: { title: string; defaultPath: string; format: string }[] = [];
  readonly written: { path: string; data: string | Uint8Array }[] = [];
  readonly printed: {
    document: { title: string; markdown: string };
    options: PrintToPDFOptions;
  }[] = [];

  chooseFile(options: { title: string; defaultPath: string; format: string }) {
    this.dialogs.push(options);
    return Promise.resolve(this.chosen);
  }

  writeFile(path: string, data: string | Uint8Array) {
    this.written.push({ path, data });
    return Promise.resolve();
  }

  printToPdf(document: { title: string; markdown: string }, options: PrintToPDFOptions) {
    this.printed.push({ document, options });
    return Promise.resolve(new Uint8Array([37, 80, 68, 70]));
  }
}

describe('exportFile', () => {
  it('writes Markdown as it came and adds the extension', async () => {
    // Arrange
    const fixture = new Fixture();

    // Act
    const path = await exportFile(fixture, 'markdown', REQUEST);

    // Assert
    expect(path).toBe('/out/review.md');
    expect(fixture.dialogs).toEqual([
      { title: 'Экспорт сессии в Markdown', defaultPath: '/work/app/Ревью.md', format: 'markdown' },
    ]);
    expect(fixture.written).toEqual([{ path: '/out/review.md', data: REQUEST.markdown }]);
    expect(fixture.printed).toEqual([]);
  });

  it('prints PDF on A4 with the title in the header and page numbers', async () => {
    // Arrange
    const fixture = new Fixture();
    fixture.chosen = '/out/review.PDF';

    // Act
    const path = await exportFile(fixture, 'pdf', REQUEST);

    // Assert
    expect(path).toBe('/out/review.PDF');
    expect(fixture.printed).toEqual([
      { document: { title: 'Ревью', markdown: REQUEST.markdown }, options: PDF_OPTIONS },
    ]);
    expect(PDF_OPTIONS).toMatchObject({ pageSize: 'A4', displayHeaderFooter: true });
    expect(PDF_OPTIONS.headerTemplate).toContain('class="title"');
    expect(PDF_OPTIONS.footerTemplate).toContain('class="pageNumber"');
    expect(fixture.written).toEqual([
      { path: '/out/review.PDF', data: new Uint8Array([37, 80, 68, 70]) },
    ]);
  });

  it('writes nothing when the dialog is cancelled', async () => {
    // Arrange
    const fixture = new Fixture();
    fixture.chosen = null;

    // Act
    const path = await exportFile(fixture, 'pdf', REQUEST);

    // Assert
    expect(path).toBeNull();
    expect(fixture.printed).toEqual([]);
    expect(fixture.written).toEqual([]);
  });
});
