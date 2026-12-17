import { describe, expect, it } from 'vitest';
import { resolveBinary, type BinaryContext } from './binary';

const base: BinaryContext = {
  configured: null,
  env: {},
  packaged: false,
  resourcesPath: '/Applications/Harness.app/Contents/Resources',
  appPath: '/work/local-llm-demo/harness-desktop',
};

describe('resolveBinary', () => {
  it('prefers the settings over HARNESS_BIN', () => {
    // Arrange
    const context = { ...base, configured: '/opt/harness', env: { HARNESS_BIN: '/env/harness' } };

    // Act
    const binary = resolveBinary(context);

    // Assert
    expect(binary).toEqual({ path: '/opt/harness', source: 'settings' });
  });

  it('takes HARNESS_BIN when the settings name none', () => {
    // Arrange
    const context = { ...base, env: { HARNESS_BIN: '/env/harness' } };

    // Act
    const binary = resolveBinary(context);

    // Assert
    expect(binary).toEqual({ path: '/env/harness', source: 'env' });
  });

  it('falls back to the bundled binary, or the repository one in dev', () => {
    // Arrange
    const packaged = { ...base, packaged: true };

    // Act
    const bundled = resolveBinary(packaged);
    const dev = resolveBinary(base);

    // Assert
    expect(bundled).toEqual({
      path: '/Applications/Harness.app/Contents/Resources/bin/harness',
      source: 'bundled',
    });
    expect(dev).toEqual({ path: '/work/local-llm-demo/bin/harness', source: 'dev' });
  });
});
