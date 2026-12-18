import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import { RpcErrorCode, type Compaction } from '@shared/protocol';
import {
  answerText,
  appendText,
  appendToolCall,
  applyToolResult,
  historyToEntries,
  outcomeOf,
  requestOf,
  settleTools,
  type AssistantEntry,
  type ChatEntry,
  type InfoEntry,
} from '../lib/chat';
import type { WorkspaceStore } from './workspace';

export interface ChatNotice {
  tone: 'info' | 'error';
  text: string;
}

export interface ChatState {
  /** Session the entries belong to. */
  sessionId: string | null;
  entries: ChatEntry[];
  /** History of the session is loading. */
  loading: boolean;
  /** Key of the assistant entry of the turn in progress. */
  activeKey: string | null;
  /** Id of the turn in progress, once the harness has named it. */
  activeTurnId: string | null;
  notice: ChatNotice | null;

  send(text: string): Promise<void>;
  cancel(): Promise<void>;
  /** Sends the request of an assistant entry again. */
  retry(key: string): Promise<void>;
  /**
   * Saves the latest answer (`answer.save`) into `path`, relative paths against the project;
   * without a path, into a file chosen in the system dialog.
   */
  saveAnswer(path?: string): Promise<void>;
  /** Adds the output of a slash command to the feed. */
  addInfo(title: string, lines?: readonly string[], tone?: InfoEntry['tone']): void;
  /** Adds the note of a manual compaction (`session.compact`). */
  addCompaction(compaction: Compaction): void;
  /** Shows a short message over the feed. */
  notify(notice: ChatNotice): void;
  copyText(text: string): Promise<boolean>;
  copyAnswer(key: string): Promise<boolean>;
  dismissNotice(): void;
  /** Stops following the harness and the workspace. */
  dispose(): void;
}

export type ChatStore = StoreApi<ChatState>;

/**
 * Chat of the current session over the harness API: sends turns, assembles the streamed
 * notifications into entries, restores history when the session changes.
 */
export function createChatStore(api: HarnessApi, workspace: WorkspaceStore): ChatStore {
  let nextKey = 1;
  const newKey = (prefix: string) => `${prefix}-${String(nextKey++)}`;
  // A cancel asked before `turn.send` returned the turn id.
  let cancelRequested = false;
  const subscriptions: (() => void)[] = [];

  const store = createStore<ChatState>()((set, get) => ({
    sessionId: null,
    entries: [],
    loading: false,
    activeKey: null,
    activeTurnId: null,
    notice: null,

    async send(text) {
      const trimmed = text.trim();
      const { session, connected } = workspace.getState();
      if (trimmed === '' || session === null || !connected || get().activeKey !== null) {
        return;
      }
      const assistantKey = newKey('turn');
      set({
        entries: [
          ...get().entries,
          { kind: 'user', key: newKey('user'), text: trimmed },
          {
            kind: 'assistant',
            key: assistantKey,
            turnId: null,
            blocks: [],
            phase: 'streaming',
            error: null,
            finishedAt: null,
            durationMs: null,
          },
        ],
        activeKey: assistantKey,
        activeTurnId: null,
        notice: null,
      });
      try {
        const { turnId } = await api.turn.send({ text: trimmed });
        if (get().activeKey === assistantKey && get().activeTurnId === null) {
          claimTurn(turnId);
        }
      } catch (error) {
        if (get().activeKey === assistantKey) {
          failActive(describe(error));
        }
      }
    },

    async cancel() {
      const { activeKey, activeTurnId } = get();
      if (activeKey === null) {
        return;
      }
      if (activeTurnId === null) {
        cancelRequested = true;
        return;
      }
      try {
        await api.turn.cancel({ turnId: activeTurnId });
      } catch (error) {
        set({ notice: { tone: 'error', text: describe(error) } });
      }
    },

    async retry(key) {
      const request = requestOf(get().entries, key);
      if (request !== null) {
        await get().send(request);
      }
    },

    async saveAnswer(target) {
      const session = workspace.getState().session;
      if (session === null || get().activeKey !== null) {
        return;
      }
      const path =
        target === undefined || target === ''
          ? await api.dialog.saveFile({
              title: 'Сохранить ответ',
              defaultPath: `${session.cwd}/${answerFileName(new Date())}`,
            })
          : target.startsWith('/')
            ? target
            : `${session.cwd}/${target}`;
      if (path === null) {
        return;
      }
      try {
        const { file, characters } = await api.answer.save({ path });
        set({
          notice: {
            tone: 'info',
            text: `Ответ сохранён в ${file} (${characters.toLocaleString('ru-RU')} симв.)`,
          },
        });
      } catch (error) {
        set({ notice: { tone: 'error', text: describe(error) } });
      }
    },

    async copyText(text) {
      try {
        await api.clipboard.writeText(text);
        return true;
      } catch {
        return false;
      }
    },

    async copyAnswer(key) {
      const entry = get().entries.find(
        (item): item is AssistantEntry => item.kind === 'assistant' && item.key === key,
      );
      return entry === undefined ? false : get().copyText(answerText(entry));
    },

    addInfo(title, lines = [], tone = 'info') {
      set({
        entries: [
          ...get().entries,
          { kind: 'info', key: newKey('info'), tone, title, lines: [...lines] },
        ],
      });
    },

    addCompaction(compaction) {
      set({
        entries: [...get().entries, { kind: 'compaction', key: newKey('compaction'), compaction }],
      });
    },

    notify(notice) {
      set({ notice });
    },

    dismissNotice() {
      set({ notice: null });
    },

    dispose() {
      for (const unsubscribe of subscriptions.splice(0)) {
        unsubscribe();
      }
    },
  }));

  const get = store.getState;
  const set = store.setState;

  function claimTurn(turnId: string): void {
    set({ activeTurnId: turnId });
    if (cancelRequested) {
      cancelRequested = false;
      void api.turn.cancel({ turnId }).catch(() => undefined);
    }
  }

  /** Applies a change to the entry of the turn in progress, if the notification is for it. */
  function updateTurn(turnId: string, change: (entry: AssistantEntry) => AssistantEntry): boolean {
    const { activeKey, activeTurnId } = get();
    if (activeKey === null || (activeTurnId !== null && activeTurnId !== turnId)) {
      return false;
    }
    if (activeTurnId === null) {
      // Notifications can overtake the `turn.send` response: the first one names the turn.
      claimTurn(turnId);
    }
    set({
      entries: get().entries.map((entry) =>
        entry.kind === 'assistant' && entry.key === activeKey
          ? change({ ...entry, turnId })
          : entry,
      ),
    });
    return true;
  }

  function finishTurn(turnId: string, change: Partial<AssistantEntry>): void {
    const updated = updateTurn(turnId, (entry) => ({
      ...entry,
      ...change,
      blocks: settleTools(entry.blocks),
      finishedAt: new Date().toISOString(),
    }));
    if (updated) {
      set({ activeKey: null, activeTurnId: null });
      cancelRequested = false;
      // The first turn stores a new session: the sidebar should list it.
      void workspace.getState().refreshSessions();
      void workspace.getState().refreshContext();
    }
  }

  function failActive(message: string): void {
    const { activeKey } = get();
    if (activeKey === null) {
      return;
    }
    set({
      entries: get().entries.map((entry) =>
        entry.kind === 'assistant' && entry.key === activeKey
          ? {
              ...entry,
              phase: 'failed',
              error: message,
              blocks: settleTools(entry.blocks),
              finishedAt: new Date().toISOString(),
            }
          : entry,
      ),
      activeKey: null,
      activeTurnId: null,
    });
    cancelRequested = false;
  }

  async function loadHistory(sessionId: string): Promise<void> {
    set({ loading: true });
    try {
      const { messages } = await api.session.history({ sessionId });
      if (get().sessionId === sessionId) {
        // A turn sent while the history was loading stays after it.
        set({ entries: [...historyToEntries(messages), ...get().entries] });
      }
    } catch (error) {
      // A session that has not been stored yet has no history.
      const unknown = isHarnessFailure(error) && error.code === RpcErrorCode.SESSION_NOT_FOUND;
      if (!unknown && get().sessionId === sessionId) {
        set({ notice: { tone: 'error', text: describe(error) } });
      }
    } finally {
      if (get().sessionId === sessionId) {
        set({ loading: false });
      }
    }
  }

  function followSession(): void {
    const { session, connected } = workspace.getState();
    if (!connected) {
      failActive('Соединение с harness потеряно');
    }
    const sessionId = session?.sessionId ?? null;
    if (sessionId === get().sessionId) {
      return;
    }
    failActive('Сессия сменилась');
    set({ sessionId, entries: [], loading: false, notice: null });
    if (sessionId !== null && connected) {
      void loadHistory(sessionId);
    }
  }

  subscriptions.push(
    api.on('turn.thinking', ({ turnId, text }) => {
      updateTurn(turnId, (entry) => ({
        ...entry,
        blocks: appendText(entry.blocks, 'thinking', text),
      }));
    }),
    api.on('turn.content', ({ turnId, text }) => {
      updateTurn(turnId, (entry) => ({ ...entry, blocks: appendText(entry.blocks, 'text', text) }));
    }),
    api.on('turn.toolCall', ({ turnId, callId, name, arguments: args }) => {
      updateTurn(turnId, (entry) => ({
        ...entry,
        blocks: appendToolCall(entry.blocks, { callId, name, arguments: args }),
      }));
    }),
    api.on('turn.toolResult', (result) => {
      updateTurn(result.turnId, (entry) => ({
        ...entry,
        blocks: applyToolResult(entry.blocks, result.callId, result.name, outcomeOf(result)),
      }));
    }),
    api.on('turn.complete', ({ turnId, status, durationMs }) => {
      finishTurn(turnId, { phase: status, durationMs });
    }),
    api.on('turn.error', ({ turnId, message }) => {
      finishTurn(turnId, { phase: 'failed', error: message });
    }),
    api.on('memory.changed', ({ entry, action }) => {
      const { activeKey } = get();
      if (activeKey === null) {
        get().addInfo(`${action === 'saved' ? 'Запомнено' : 'Забыто'}: ${entry.text}`);
        return;
      }
      set({
        entries: get().entries.map((item) =>
          item.kind === 'assistant' && item.key === activeKey
            ? { ...item, blocks: [...item.blocks, { type: 'memory', action, entry }] }
            : item,
        ),
      });
    }),
    api.on('session.compacted', (compaction) => {
      if (compaction.compacted) {
        get().addCompaction(compaction);
      }
    }),
    workspace.subscribe((state, previous) => {
      if (state.session !== previous.session || state.connected !== previous.connected) {
        followSession();
      }
    }),
  );
  followSession();

  return store;
}

function answerFileName(now: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  const date = `${String(now.getFullYear())}${pad(now.getMonth() + 1)}${pad(now.getDate())}`;
  return `answer-${date}-${pad(now.getHours())}${pad(now.getMinutes())}.md`;
}

function describe(error: unknown): string {
  if (isHarnessFailure(error)) {
    return error.message;
  }
  return error instanceof Error ? error.message : String(error);
}
