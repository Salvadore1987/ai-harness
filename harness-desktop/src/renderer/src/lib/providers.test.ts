import { describe, expect, it } from 'vitest';
import type { ProviderDefinition, ProviderPreset } from '@shared/protocol';
import {
  baseUrlHost,
  editProviderForm,
  keyNeeded,
  newProviderForm,
  parseHeaders,
  parseModels,
  signsInWithSubscription,
  toProviderDraft,
} from './providers';

const DEEPSEEK: ProviderPreset = {
  id: 'deepseek',
  displayName: 'DeepSeek',
  kind: 'openai-compatible',
  baseUrl: 'https://api.deepseek.com',
  defaultModel: 'deepseek-v4-pro',
  keyRequired: true,
  keysPage: 'https://platform.deepseek.com/api_keys',
  models: [],
  options: [],
};

const CLAUDE_CODE: ProviderPreset = {
  id: 'claude-code',
  displayName: 'Claude Code',
  kind: 'claude-code',
  baseUrl: 'https://api.anthropic.com',
  defaultModel: 'opus',
  keyRequired: false,
  keysPage: null,
  models: [],
  options: [
    { name: 'executable', type: 'text', choices: [], defaultValue: null },
    {
      name: 'auth',
      type: 'choice',
      choices: [
        { value: 'subscription', requiresKey: false },
        { value: 'api-key', requiresKey: true },
      ],
      defaultValue: 'subscription',
    },
    { name: 'maxTurns', type: 'positive-integer', choices: [], defaultValue: null },
  ],
};

describe('newProviderForm', () => {
  it('suggests the preset id, or the first free numbered one', () => {
    // Act
    const free = newProviderForm(DEEPSEEK, ['ollama']);
    const taken = newProviderForm(DEEPSEEK, ['deepseek', 'deepseek-2']);

    // Assert
    expect(free.provider).toBe('deepseek');
    expect(taken.provider).toBe('deepseek-3');
    expect(taken.mode).toBe('create');
  });
});

describe('editProviderForm', () => {
  it('starts from the values the user set, never from a key', () => {
    // Arrange
    const definition: ProviderDefinition = {
      provider: 'work',
      displayName: 'Work',
      kind: 'openai-compatible',
      preset: 'deepseek',
      baseUrl: 'https://api.deepseek.com',
      defaultModel: 'deepseek-v4-pro',
      models: [],
      headers: { 'X-Team': 'core' },
      fallbackContextLength: 65536,
      options: {},
      source: 'stored',
      hasKey: true,
      keyHint: '1234',
      overrides: {
        displayName: 'Work',
        baseUrl: null,
        defaultModel: null,
        models: [{ name: 'deepseek-flash', contextLength: 1048576, reasoning: true }],
        options: { auth: 'api-key' },
      },
    };

    // Act
    const form = editProviderForm(definition);

    // Assert
    expect(form).toEqual({
      mode: 'update',
      preset: 'deepseek',
      provider: 'work',
      displayName: 'Work',
      apiKey: '',
      baseUrl: '',
      defaultModel: '',
      models: 'deepseek-flash 1048576 reasoning',
      headers: 'X-Team: core',
      fallbackContextLength: '65536',
      options: { auth: 'api-key' },
    });
  });
});

describe('parsing', () => {
  it('reads models and headers by line', () => {
    // Act
    const models = parseModels('deepseek-v4-pro 1048576 reasoning\n\n  local  \n');
    const headers = parseHeaders('X-Team: core\nX-Trace: a:b');

    // Assert
    expect(models).toEqual({
      ok: true,
      value: [
        { name: 'deepseek-v4-pro', contextLength: 1048576, reasoning: true },
        { name: 'local', contextLength: null, reasoning: false },
      ],
    });
    expect(headers).toEqual({ ok: true, value: { 'X-Team': 'core', 'X-Trace': 'a:b' } });
  });

  it('refuses lines it cannot read', () => {
    // Act & Assert
    expect(parseModels('model big').ok).toBe(false);
    expect(parseHeaders('no colon').ok).toBe(false);
    expect(parseHeaders('Bad Name: x').ok).toBe(false);
  });
});

describe('toProviderDraft', () => {
  it('turns empty fields into null so the preset applies', () => {
    // Arrange
    const form = { ...newProviderForm(DEEPSEEK, []), apiKey: ' sk-1 ', baseUrl: '  ' };

    // Act
    const draft = toProviderDraft(form);

    // Assert
    expect(draft).toEqual({
      ok: true,
      value: {
        provider: 'deepseek',
        preset: 'deepseek',
        displayName: null,
        baseUrl: null,
        defaultModel: null,
        models: [],
        headers: {},
        fallbackContextLength: null,
        options: {},
        apiKey: 'sk-1',
      },
    });
  });

  it('sends the own option values and leaves out the empty ones', () => {
    // Arrange
    const form = {
      ...newProviderForm(CLAUDE_CODE, []),
      options: { executable: ' ~/bin/claude ', auth: 'api-key', maxTurns: '' },
    };

    // Act
    const draft = toProviderDraft(form);

    // Assert
    expect(draft.ok && draft.value.options).toEqual({
      executable: '~/bin/claude',
      auth: 'api-key',
    });
  });

  it('refuses an id the harness would refuse and a context that is not a number', () => {
    // Arrange
    const base = newProviderForm(DEEPSEEK, []);

    // Act & Assert
    expect(toProviderDraft({ ...base, provider: 'Work DeepSeek' }).ok).toBe(false);
    expect(toProviderDraft({ ...base, fallbackContextLength: '64k' }).ok).toBe(false);
  });
});

describe('keyNeeded', () => {
  it('follows the preset and the chosen value that requires a key', () => {
    // Arrange
    const subscription = newProviderForm(CLAUDE_CODE, []);
    const apiKey = { ...subscription, options: { auth: 'api-key' } };

    // Act & Assert
    expect(keyNeeded(newProviderForm(DEEPSEEK, []), DEEPSEEK)).toBe(true);
    expect(keyNeeded(subscription, CLAUDE_CODE)).toBe(false);
    expect(keyNeeded(apiKey, CLAUDE_CODE)).toBe(true);
    expect(signsInWithSubscription(subscription, CLAUDE_CODE)).toBe(true);
    expect(signsInWithSubscription(apiKey, CLAUDE_CODE)).toBe(false);
    expect(signsInWithSubscription(newProviderForm(DEEPSEEK, []), DEEPSEEK)).toBe(false);
  });
});

describe('baseUrlHost', () => {
  it('keeps the host with its port and a text that is no URL', () => {
    // Act
    const hosts = ['http://localhost:11434', 'https://api.openai.com/v1', 'свой'].map(baseUrlHost);

    // Assert
    expect(hosts).toEqual(['localhost:11434', 'api.openai.com', 'свой']);
  });
});
