import { describe, expect, it } from 'vitest';
import { resolveModel, shortModelName } from './models';

const HF = 'hf.co/HauhauCS/Qwen3.8-27B-Uncensored-HauhauCS-Aggressive-MTP-GGUF:IQ2_M';

describe('shortModelName', () => {
  it('keeps short names as they are', () => {
    // Arrange
    const names = ['qwen3.5:27b', 'claude-sonnet-5-5', 'bge-m3:latest'];

    // Act
    const short = names.map((name) => shortModelName(name));

    // Assert
    expect(short).toEqual(names);
  });

  it('drops the registry and namespace and cuts the middle, keeping the tag', () => {
    // Arrange
    const name = HF;

    // Act
    const short = shortModelName(name);

    // Assert
    expect(short).toHaveLength(32);
    expect(short.startsWith('Qwen3.8-27B-')).toBe(true);
    expect(short.endsWith('GGUF:IQ2_M')).toBe(true);
    expect(short).toContain('…');
  });

  it('keeps a short namespaced name whole without the namespace', () => {
    // Arrange
    const name = 'library/llama3:8b';

    // Act
    const short = shortModelName(name);

    // Assert
    expect(short).toBe('llama3:8b');
  });
});

describe('resolveModel', () => {
  const names = ['qwen3.5:27b', 'qwen3-embedding:8b', HF];

  it('takes the exact name, or a unique prefix of the full or short name', () => {
    // Arrange
    const typed = ['qwen3.5:27b', 'Qwen3.8', 'hf.co/Hauhau', 'qwen3-e'];

    // Act
    const resolved = typed.map((value) => resolveModel(names, value));

    // Assert
    expect(resolved).toEqual(['qwen3.5:27b', HF, HF, 'qwen3-embedding:8b']);
  });

  it('gives null for an ambiguous or unknown prefix', () => {
    // Arrange
    const typed = ['qwen3', 'llama'];

    // Act
    const resolved = typed.map((value) => resolveModel(names, value));

    // Assert
    expect(resolved).toEqual([null, null]);
  });
});
