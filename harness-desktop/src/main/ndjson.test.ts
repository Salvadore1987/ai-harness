import { describe, expect, it } from 'vitest';
import { NdjsonDecoder, encodeLine } from './ndjson';

describe('NdjsonDecoder', () => {
  it('returns complete lines and keeps the partial tail', () => {
    // Arrange
    const decoder = new NdjsonDecoder();

    // Act
    const first = decoder.push('{"a":1}\n{"b":');
    const second = decoder.push('2}\n');

    // Assert
    expect(first).toEqual(['{"a":1}']);
    expect(second).toEqual(['{"b":2}']);
  });

  it('reassembles a UTF-8 character split across chunks', () => {
    // Arrange
    const decoder = new NdjsonDecoder();
    const bytes = new TextEncoder().encode('{"text":"Привет"}\n');

    // Act
    const lines = [...decoder.push(bytes.subarray(0, 10)), ...decoder.push(bytes.subarray(10))];

    // Assert
    expect(lines).toEqual(['{"text":"Привет"}']);
  });

  it('accepts CRLF and skips blank lines', () => {
    // Arrange
    const decoder = new NdjsonDecoder();

    // Act
    const lines = decoder.push('{"a":1}\r\n\n  \n{"b":2}\n');

    // Assert
    expect(lines).toEqual(['{"a":1}', '{"b":2}']);
  });

  it('flushes the rest without a trailing newline', () => {
    // Arrange
    const decoder = new NdjsonDecoder();
    decoder.push('{"a":1}');

    // Act
    const rest = decoder.flush();

    // Assert
    expect(rest).toBe('{"a":1}');
    expect(decoder.flush()).toBeNull();
  });

  it('encodes one message per line', () => {
    // Arrange
    const message = { text: 'a\nb' };

    // Act
    const line = encodeLine(message);

    // Assert
    expect(line).toBe('{"text":"a\\nb"}\n');
  });
});
