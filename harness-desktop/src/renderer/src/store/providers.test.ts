import { describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import type { ProviderDefinition, ProviderDraft, ProviderPreset } from '@shared/protocol';
import { createProvidersStore, type ProvidersStore } from './providers';
import type { ConfirmRequest, WorkspaceStore } from './workspace';

function definition(provider: string, source: 'stored' | 'environment'): ProviderDefinition {
  return {
    provider,
    displayName: provider,
    kind: 'openai-compatible',
    preset: source === 'stored' ? 'deepseek' : null,
    baseUrl: 'https://api.deepseek.com',
    defaultModel: 'deepseek-v4-pro',
    models: [],
    headers: {},
    fallbackContextLength: null,
    options: {},
    source,
    hasKey: true,
    keyHint: '5678',
    overrides: null,
  };
}

const PRESET: ProviderPreset = {
  id: 'deepseek',
  displayName: 'DeepSeek',
  kind: 'openai-compatible',
  baseUrl: 'https://api.deepseek.com',
  defaultModel: 'deepseek-v4-pro',
  keyRequired: true,
  keysPage: null,
  models: [],
  options: [],
};

const DRAFT: ProviderDraft = { provider: 'work', preset: 'deepseek', apiKey: 'sk-5678' };

type Listener = (params: unknown) => void;

/** Harness double over an in-memory list of providers; records the calls. */
class Fixture {
  readonly calls: string[] = [];
  definitions: ProviderDefinition[] = [definition('ollama', 'environment')];
  failure: HarnessFailure | null = null;
  readonly listeners = new Map<string, Listener>();
  readonly workspace = createStore(() => ({
    connected: true,
    confirm: null as ConfirmRequest | null,
    requestConfirm: (request: ConfirmRequest) => {
      this.workspace.setState({ confirm: request });
    },
    refreshProviders: () => {
      this.calls.push('workspace providers');
      return Promise.resolve();
    },
  }));

  readonly api = {
    on: (method: string, listener: Listener) => {
      this.listeners.set(method, listener);
      return () => undefined;
    },
    provider: {
      definitions: () => {
        this.calls.push('definitions');
        return Promise.resolve({ providers: this.definitions });
      },
      presets: () => {
        this.calls.push('presets');
        return Promise.resolve({ presets: [PRESET] });
      },
      test: ({ draft }: { draft: ProviderDraft }) => {
        this.calls.push(`test ${draft.provider}`);
        return this.answer({ provider: draft.provider, models: ['deepseek-v4-pro'], reply: 'OK' });
      },
      save: ({ mode, draft }: { mode: string; draft: ProviderDraft }) => {
        this.calls.push(`save ${mode} ${draft.provider}`);
        const saved = definition(draft.provider, 'stored');
        if (this.failure === null) {
          this.definitions = [...this.definitions, saved];
        }
        return this.answer(saved);
      },
      delete: ({ provider }: { provider: string }) => {
        this.calls.push(`delete ${provider}`);
        if (this.failure === null) {
          this.definitions = this.definitions.filter((item) => item.provider !== provider);
        }
        return this.answer({ provider, environmentRestored: false });
      },
    },
  };

  store(): ProvidersStore {
    return createProvidersStore(
      this.api as unknown as HarnessApi,
      this.workspace as unknown as WorkspaceStore,
    );
  }

  private answer<T>(value: T): Promise<T> {
    if (this.failure !== null) {
      // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
      return Promise.reject(this.failure);
    }
    return Promise.resolve(value);
  }
}

const DUPLICATE: HarnessFailure = {
  code: -32000,
  message: 'Провайдер work уже есть',
  harnessCode: '200008',
};

describe('providers store', () => {
  it('loads the configurations and the presets once', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();

    // Act
    await store.getState().refresh();
    await store.getState().refresh();

    // Assert
    expect(store.getState().loaded).toBe(true);
    expect(store.getState().presets).toEqual([PRESET]);
    expect(fixture.calls).toEqual(['presets', 'definitions', 'definitions']);
  });

  it('tries a draft and reports the answer without changing the list', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();

    // Act
    const outcome = await store.getState().test(DRAFT);

    // Assert
    expect(outcome).toEqual({
      ok: true,
      value: { provider: 'work', models: ['deepseek-v4-pro'], reply: 'OK' },
    });
    expect(store.getState().busy).toBe(false);
    expect(fixture.calls).toEqual(['test work']);
  });

  it('saves a provider, then refreshes its list and the workspace providers', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    await store.getState().refresh();
    fixture.calls.length = 0;

    // Act
    const outcome = await store.getState().save('create', DRAFT);

    // Assert
    expect(outcome.ok).toBe(true);
    expect(store.getState().definitions.map((item) => item.provider)).toEqual(['ollama', 'work']);
    expect(fixture.calls).toEqual(['save create work', 'definitions', 'workspace providers']);
  });

  it('returns the refusal of a save to the form', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    fixture.failure = DUPLICATE;

    // Act
    const outcome = await store.getState().save('create', DRAFT);

    // Assert
    expect(outcome).toEqual({ ok: false, error: 'Провайдер work уже есть' });
    expect(store.getState().error).toBeNull();
    expect(fixture.calls).toEqual(['save create work']);
  });

  it('deletes a provider only after the confirmation', async () => {
    // Arrange
    const fixture = new Fixture();
    fixture.definitions = [...fixture.definitions, definition('work', 'stored')];
    const store = fixture.store();
    await store.getState().refresh();
    fixture.calls.length = 0;

    // Act
    store.getState().requestDelete('work');
    const pending = fixture.workspace.getState().confirm;
    await pending?.onConfirm();

    // Assert
    expect(pending?.title).toBe('Удалить провайдера work?');
    expect(pending?.danger).toBe(true);
    expect(fixture.calls).toEqual(['delete work', 'definitions', 'workspace providers']);
    expect(store.getState().definitions.map((item) => item.provider)).toEqual(['ollama']);
  });

  it('shows a refused delete as the error of the list', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    fixture.failure = { ...DUPLICATE, message: 'Провайдер work используется в текущей сессии' };

    // Act
    store.getState().requestDelete('work');
    await fixture.workspace.getState().confirm?.onConfirm();

    // Assert
    expect(store.getState().error).toBe('Провайдер work используется в текущей сессии');
  });

  it('follows provider.changed of the harness', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    await store.getState().refresh();
    fixture.calls.length = 0;
    fixture.definitions = [...fixture.definitions, definition('cli', 'stored')];

    // Act
    fixture.listeners.get('provider.changed')?.({ provider: 'cli', action: 'saved' });
    await new Promise((resolve) => setTimeout(resolve, 0));

    // Assert
    expect(store.getState().definitions.map((item) => item.provider)).toContain('cli');
    expect(fixture.calls).toEqual(['definitions', 'workspace providers']);
  });
});
