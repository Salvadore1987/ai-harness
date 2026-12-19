import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import type {
  Provider,
  ProviderDefinition,
  ProviderDraft,
  ProviderPreset,
  ProviderTestResult,
} from '@shared/protocol';
import type { WorkspaceStore } from './workspace';

/** Result of a try or a save: the form shows the error next to its buttons. */
export type ProviderOutcome<T> = { ok: true; value: T } | { ok: false; error: string };

export interface ProvidersState {
  /** Configurations of every provider; never a key, only `hasKey` and `keyHint`. */
  definitions: ProviderDefinition[];
  presets: ProviderPreset[];
  loaded: boolean;
  /** A try, a save or a delete is in flight. */
  busy: boolean;
  /** Error of loading or deleting; the form keeps its own. */
  error: string | null;

  /** Loads the configurations and, once, the presets. */
  refresh(): Promise<void>;
  /** Tries a configuration, saved or not: lists the models and asks the default model. */
  test(draft: ProviderDraft): Promise<ProviderOutcome<ProviderTestResult>>;
  save(
    mode: 'create' | 'update',
    draft: ProviderDraft,
  ): Promise<ProviderOutcome<ProviderDefinition>>;
  /** Asks to confirm, then deletes a stored provider and its key. */
  requestDelete(provider: Provider): void;
  dismissError(): void;
}

export type ProvidersStore = StoreApi<ProvidersState>;

/**
 * Provider configurations of the settings tab. A save or a delete refreshes the list and the
 * providers of the workspace (the composer, the indicator, the startup choice); so does the
 * `provider.changed` notification.
 */
export function createProvidersStore(api: HarnessApi, workspace: WorkspaceStore): ProvidersStore {
  const store = createStore<ProvidersState>()((set, get) => {
    async function load(): Promise<void> {
      const presets =
        get().presets.length > 0 ? get().presets : (await api.provider.presets({})).presets;
      const { providers } = await api.provider.definitions({});
      set({ definitions: providers, presets, loaded: true, error: null });
    }

    async function attempt<T>(action: () => Promise<T>): Promise<ProviderOutcome<T>> {
      set({ busy: true });
      try {
        return { ok: true, value: await action() };
      } catch (error) {
        return { ok: false, error: describe(error) };
      } finally {
        set({ busy: false });
      }
    }

    return {
      definitions: [],
      presets: [],
      loaded: false,
      busy: false,
      error: null,

      async refresh() {
        if (!workspace.getState().connected) {
          return;
        }
        try {
          await load();
        } catch (error) {
          set({ error: describe(error) });
        }
      },

      test(draft) {
        return attempt(() => api.provider.test({ draft }));
      },

      async save(mode, draft) {
        const outcome = await attempt(() => api.provider.save({ mode, draft }));
        if (outcome.ok) {
          await changed();
        }
        return outcome;
      },

      requestDelete(provider) {
        const definition = get().definitions.find((item) => item.provider === provider);
        const name = definition?.displayName ?? provider;
        workspace.getState().requestConfirm({
          title: `Удалить провайдера ${name}?`,
          message: `Настройки ${provider} и его API-ключ будут удалены. Сохранённые сессии останутся, но продолжить их без провайдера не получится.`,
          confirmLabel: 'Удалить',
          danger: true,
          onConfirm: async () => {
            const outcome = await attempt(() => api.provider.delete({ provider }));
            if (outcome.ok) {
              await changed();
            } else {
              set({ error: outcome.error });
            }
          },
        });
      },

      dismissError() {
        set({ error: null });
      },
    };
  });

  /** A provider was saved or removed: the settings list and the workspace providers follow. */
  async function changed(): Promise<void> {
    await Promise.all([
      store.getState().loaded ? store.getState().refresh() : Promise.resolve(),
      workspace.getState().refreshProviders(),
    ]);
  }

  api.on('provider.changed', () => {
    void changed();
  });
  workspace.subscribe((state, previous) => {
    if (state.connected && !previous.connected && store.getState().loaded) {
      void store.getState().refresh();
    }
  });
  return store;
}

function describe(error: unknown): string {
  if (isHarnessFailure(error)) {
    return error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
