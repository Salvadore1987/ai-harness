import { mkdtemp, rm, stat } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, describe, expect, it } from 'vitest';
import { chatsDirectory, ensureChatsDirectory } from './chats';

describe('chatsDirectory', () => {
  it('lies in ~/.harness without HARNESS_HOME', () => {
    // Arrange
    const env = {};

    // Act
    const path = chatsDirectory(env, '/Users/me');

    // Assert
    expect(path).toBe('/Users/me/.harness/chats');
  });

  it('ignores a blank HARNESS_HOME', () => {
    // Arrange
    const env = { HARNESS_HOME: '  ' };

    // Act
    const path = chatsDirectory(env, '/Users/me');

    // Assert
    expect(path).toBe('/Users/me/.harness/chats');
  });

  it('lies in an absolute HARNESS_HOME', () => {
    // Arrange
    const env = { HARNESS_HOME: '/data/harness/' };

    // Act
    const path = chatsDirectory(env, '/Users/me');

    // Assert
    expect(path).toBe('/data/harness/chats');
  });

  it('takes a relative HARNESS_HOME from the home folder', () => {
    // Arrange
    const env = { HARNESS_HOME: 'agents/harness' };

    // Act
    const path = chatsDirectory(env, '/Users/me');

    // Assert
    expect(path).toBe('/Users/me/agents/harness/chats');
  });
});

describe('ensureChatsDirectory', () => {
  let root: string | null = null;

  afterEach(async () => {
    if (root !== null) {
      await rm(root, { recursive: true, force: true });
      root = null;
    }
  });

  it('creates the folder with its parents and accepts one that exists', async () => {
    // Arrange
    root = await mkdtemp(join(tmpdir(), 'harness-chats-'));
    const path = join(root, '.harness', 'chats');

    // Act
    const first = await ensureChatsDirectory(path);
    const second = await ensureChatsDirectory(path);

    // Assert
    expect([first, second]).toEqual([path, path]);
    expect((await stat(path)).isDirectory()).toBe(true);
  });
});
