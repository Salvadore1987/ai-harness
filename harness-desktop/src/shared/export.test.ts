import { describe, expect, it } from 'vitest';
import { exportFileName, isExportFileRequest, withExtension } from './export';

describe('exportFileName', () => {
  it('keeps a Cyrillic title and adds the extension of the format', () => {
    // Act
    const name = exportFileName('Ревью CalcTest', 'pdf');

    // Assert
    expect(name).toBe('Ревью CalcTest.pdf');
  });

  it('replaces characters that file systems refuse and trims dots and spaces', () => {
    // Act
    const name = exportFileName('..a/b: c*d?  "e"', 'markdown');

    // Assert
    expect(name).toBe('a b c d e.md');
  });

  it('falls back to session for an empty title', () => {
    // Act
    const name = exportFileName(' / ', 'markdown');

    // Assert
    expect(name).toBe('session.md');
  });
});

describe('withExtension', () => {
  it('adds a missing extension and keeps a present one in any case', () => {
    // Act & Assert
    expect(withExtension('/out/a', 'pdf')).toBe('/out/a.pdf');
    expect(withExtension('/out/a.PDF', 'pdf')).toBe('/out/a.PDF');
    expect(withExtension('/out/a.md', 'pdf')).toBe('/out/a.md.pdf');
  });
});

describe('isExportFileRequest', () => {
  it('accepts only the three strings', () => {
    // Act & Assert
    expect(isExportFileRequest({ markdown: '', title: 't', defaultPath: '/a' })).toBe(true);
    expect(isExportFileRequest({ markdown: '', title: 't' })).toBe(false);
    expect(isExportFileRequest(null)).toBe(false);
  });
});
