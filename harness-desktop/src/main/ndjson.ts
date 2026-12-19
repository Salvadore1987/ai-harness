/**
 * Splits a byte stream into newline-delimited lines. UTF-8 sequences split across chunks
 * are reassembled; `\r\n` is accepted; empty lines are skipped.
 */
export class NdjsonDecoder {
  private readonly decoder = new TextDecoder('utf-8');
  private buffer = '';

  push(chunk: Uint8Array | string): string[] {
    this.buffer += typeof chunk === 'string' ? chunk : this.decoder.decode(chunk, { stream: true });
    const lines: string[] = [];
    let newline = this.buffer.indexOf('\n');
    while (newline !== -1) {
      const line = this.buffer.slice(0, newline).replace(/\r$/, '');
      this.buffer = this.buffer.slice(newline + 1);
      if (line.trim() !== '') {
        lines.push(line);
      }
      newline = this.buffer.indexOf('\n');
    }
    return lines;
  }

  /** Returns what is left without a trailing newline, then resets. */
  flush(): string | null {
    const rest = (this.buffer + this.decoder.decode()).trim();
    this.buffer = '';
    return rest === '' ? null : rest;
  }
}

export function encodeLine(message: unknown): string {
  return `${JSON.stringify(message)}\n`;
}

/** JSON members that hold secrets: their values never reach a log. */
const SECRET_MEMBER = /("apiKey"\s*:\s*)"(?:[^"\\]|\\.)*"/g;

/**
 * Masks the secrets of a protocol line, such as the `apiKey` of `provider.save`, before the line
 * is written to a log. A line cut short keeps its unfinished secret out as well.
 */
export function redactSecrets(line: string): string {
  return line
    .replace(SECRET_MEMBER, '$1"***"')
    .replace(/("apiKey"\s*:\s*)"(?:[^"\\]|\\.)*$/, '$1"***');
}
