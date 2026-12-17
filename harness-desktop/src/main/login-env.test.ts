import { describe, expect, it } from 'vitest';
import { loginShellEnv, parseMarkedEnv } from './login-env';

describe('parseMarkedEnv', () => {
  it('reads the JSON between the markers and ignores rc-file noise', () => {
    // Arrange
    const output =
      'Welcome!\n__HARNESS_ENV_START__{"ANTHROPIC_API_KEY":"k","PATH":"/opt/bin","N":1}__HARNESS_ENV_END__\nbye';

    // Act
    const env = parseMarkedEnv(output);

    // Assert
    expect(env).toEqual({ ANTHROPIC_API_KEY: 'k', PATH: '/opt/bin' });
  });

  it('returns null without markers or with broken JSON', () => {
    // Arrange
    const outputs = ['plain output', '__HARNESS_ENV_START__{oops__HARNESS_ENV_END__'];

    // Act
    const parsed = outputs.map(parseMarkedEnv);

    // Assert
    expect(parsed).toEqual([null, null]);
  });
});

describe.skipIf(process.platform === 'win32')('loginShellEnv', () => {
  it('merges the environment printed by the shell over the fallback', async () => {
    // Arrange
    const fallback = { PATH: process.env['PATH'] ?? '', FROM_FALLBACK: '1' };

    // Act
    const env = await loginShellEnv(fallback, { shell: '/bin/sh', nodePath: process.execPath });

    // Assert
    expect(env['FROM_FALLBACK']).toBe('1');
    expect(env['ELECTRON_RUN_AS_NODE']).toBeUndefined();
    expect(env['PATH']).toBeTruthy();
  });

  it('falls back when the shell cannot be started', async () => {
    // Arrange
    const fallback = { ONLY: 'fallback' };

    // Act
    const env = await loginShellEnv(fallback, { shell: '/nonexistent/shell' });

    // Assert
    expect(env).toBe(fallback);
  });
});
