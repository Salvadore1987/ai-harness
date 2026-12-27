import { createStore, type StoreApi } from 'zustand/vanilla';
import { isHarnessFailure, type HarnessApi } from '@shared/api';
import {
  RpcErrorCode,
  type ApprovalAnswer,
  type AgentMark,
  type ApprovalRequest,
  type Compaction,
  type ProjectInitResult,
} from '@shared/protocol';
import {
  answerText,
  appendText,
  appendToolCall,
  applyToolResult,
  changeAgent,
  historyToEntries,
  historyToWork,
  outcomeOf,
  requestOf,
  settleTools,
  splitFiles,
  type AssistantBlock,
  type AssistantEntry,
  type ChatEntry,
  type InfoEntry,
  type ToolBlock,
  type TurnRequest,
} from '../lib/chat';
import { AGENT_TOOL, chatMessage, CREATE_CHAT_TOOL } from '../lib/tools';
import { baseName } from '../lib/outputs';
import { isChatSession, type WorkspaceStore } from './workspace';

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
  /** Question of the harness about a tool call of the turn in progress. */
  approval: ApprovalRequest | null;
  notice: ChatNotice | null;

  /**
   * Sends a turn. With a skill the text holds the arguments of the call and may be empty; the
   * feed shows the call as `/<skill> <text>`. `files` are absolute paths to attach.
   */
  send(text: string, skill?: string, files?: readonly string[]): Promise<void>;
  /**
   * `/init`: writes `INIT.md` of the project. A model with tools gets an agent turn that shows
   * as any answer; without tools the harness answers at once and the feed gets a note.
   */
  initProject(): Promise<void>;
  cancel(): Promise<void>;
  /** Answers the open question; the comment tells the model why the call was rejected. */
  answerApproval(answer: ApprovalAnswer, comment?: string): Promise<void>;
  /** Sends the request of an assistant entry again. */
  retry(key: string): Promise<void>;
  /**
   * Saves the latest answer (`answer.save`) into `path`, relative paths against the project;
   * without a path, into a file chosen in the system dialog.
   */
  saveAnswer(path?: string): Promise<void>;
  /** Adds the output of a slash command to the feed. */
  /**
   * Opens a new session next to the current one, a chat or one of the same project, and sends
   * the message there; does nothing when the session could not be started.
   */
  fork(text: string, files?: readonly string[]): Promise<void>;
  addInfo(title: string, lines?: readonly string[], tone?: InfoEntry['tone']): void;
  /** Adds the note of a manual compaction (`session.compact`). */
  addCompaction(compaction: Compaction): void;
  /** Shows a short message over the feed. */
  notify(notice: ChatNotice): void;
  /** What the agent of a stored `agent_run` call did; empty without a record. */
  agentWork(callId: string): Promise<AssistantBlock[]>;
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
  // The turn whose message the model wrote with `chat_create`.
  let modelAskedKey: string | null = null;
  const subscriptions: (() => void)[] = [];

  const store = createStore<ChatState>()((set, get) => ({
    sessionId: null,
    entries: [],
    loading: false,
    activeKey: null,
    activeTurnId: null,
    approval: null,
    notice: null,

    async send(text, skill, files = []) {
      const trimmed = text.trim();
      if (trimmed === '' && skill === undefined) {
        return;
      }
      const shown = skill === undefined ? trimmed : `/${skill} ${trimmed}`.trim();
      const request = { kind: 'message', text: trimmed, skill: skill ?? null, files } as const;
      await startTurn(shown, request, async () => {
        const { turnId } = await api.turn.send({
          text: trimmed,
          ...(skill === undefined ? {} : { skill }),
          ...(files.length === 0 ? {} : { files: [...files] }),
        });
        return turnId;
      });
    },

    fork: (text, files) => openChat(text, false, files),

    async initProject() {
      await startTurn('/init', { kind: 'init' }, async () => {
        const result = await api.project.init();
        if (result.turnId === null) {
          noteInit(result);
          void workspace.getState().refreshContext();
        }
        return result.turnId;
      });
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

    async answerApproval(answer, comment = '') {
      const { approval } = get();
      if (approval === null) {
        return;
      }
      const { approvalId, turnId } = approval;
      set({ approval: null });
      try {
        const { accepted } = await api.approval.respond({
          approvalId,
          answer,
          comment: comment.trim(),
        });
        if (!accepted) {
          set({ notice: { tone: 'error', text: 'Вопрос уже закрыт, ответ не принят' } });
        }
      } catch (error) {
        // The call still waits: ask again unless the turn has ended or asked something else.
        const waiting = get().activeTurnId === turnId && get().approval === null;
        set({
          ...(waiting ? { approval } : {}),
          notice: { tone: 'error', text: describe(error) },
        });
      }
    },

    async retry(key) {
      const request = requestOf(get().entries, key);
      if (request?.kind === 'init') {
        await get().initProject();
      } else if (request !== null) {
        await get().send(request.text, request.skill ?? undefined, request.files);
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

    async agentWork(callId) {
      const { sessionId } = get();
      if (sessionId === null) {
        return [];
      }
      try {
        const { messages } = await api.session.agentHistory({ sessionId, subagentId: callId });
        return historyToWork(messages);
      } catch (error) {
        set({ notice: { tone: 'error', text: describe(error) } });
        return [];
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

  /**
   * Adds the request and an answer waiting for the turn, then asks the harness. `call` resolves
   * to the id of the turn, or `null` when the harness answered without one: the answer goes.
   */
  async function startTurn(
    shown: string,
    request: TurnRequest,
    call: () => Promise<string | null>,
  ): Promise<void> {
    const { session, connected } = workspace.getState();
    if (session === null || !connected || get().activeKey !== null) {
      return;
    }
    const assistantKey = newKey('turn');
    const { text, files = [] } = splitFiles(shown);
    const attached = request.kind === 'message' ? (request.files ?? []).map(baseName) : [];
    set({
      entries: [
        ...get().entries,
        { kind: 'user', key: newKey('user'), text, files: [...files, ...attached], request },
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
      const turnId = await call();
      if (get().activeKey !== assistantKey) {
        return;
      }
      if (turnId === null) {
        set({
          entries: get().entries.filter((entry) => entry.key !== assistantKey),
          activeKey: null,
          activeTurnId: null,
        });
        cancelRequested = false;
      } else if (get().activeTurnId === null) {
        claimTurn(turnId);
      }
    } catch (error) {
      if (get().activeKey === assistantKey) {
        failActive(describe(error));
      }
    }
  }

  /** Reports `/init` done without a turn: the model has no tools. */
  function noteInit({ outcome, path }: ProjectInitResult): void {
    if (outcome === 'template_created') {
      get().addInfo(`Создан шаблон ${path}`, [
        'Модель без инструментов не изучит проект: заполните разделы вручную',
      ]);
    } else {
      get().addInfo(`${path} уже есть и не изменён`, [
        'Модель без инструментов не дополнит его: правьте файл вручную',
      ]);
    }
  }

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

  /** Changes the feed of the chat, or that of the agent the event is about. */
  function changeBlocks(
    { turnId, subagentId }: AgentMark & { turnId: string },
    change: (blocks: AssistantBlock[]) => AssistantBlock[],
  ): void {
    updateTurn(turnId, (entry) => ({
      ...entry,
      blocks:
        subagentId === undefined
          ? change(entry.blocks)
          : changeAgent(entry.blocks, subagentId, (work) => ({
              ...work,
              blocks: change(work.blocks),
            })),
    }));
  }

  async function openChat(
    text: string,
    byModel: boolean,
    files?: readonly string[],
  ): Promise<void> {
    const before = workspace.getState().session;
    if (before === null) {
      return;
    }
    await (isChatSession(workspace.getState())
      ? workspace.getState().newChat()
      : workspace.getState().newProjectSession(before.cwd));
    const opened = workspace.getState().session;
    if (opened?.cwd !== before.cwd || opened.sessionId === before.sessionId) {
      return;
    }
    const sending = get().send(text, undefined, files);
    if (byModel) {
      modelAskedKey = get().activeKey;
    }
    await sending;
  }

  /** Opens the chat the model asked for in a completed turn. */
  async function openAskedChat(entry: AssistantEntry): Promise<void> {
    const call = entry.blocks.find(
      (block): block is ToolBlock =>
        block.type === 'tool' && block.name === CREATE_CHAT_TOOL && block.result?.ok === true,
    );
    const text = call === undefined ? '' : chatMessage(call.arguments);
    if (text === '') {
      return;
    }
    if (entry.key === modelAskedKey) {
      // Otherwise chats could open one another without end.
      get().addInfo('Новый чат не открыт', [
        'Этот чат начала модель; следующий откройте сами: /fork <сообщение>',
      ]);
      return;
    }
    await openChat(text, true);
  }

  function finishTurn(turnId: string, change: Partial<AssistantEntry>): void {
    const { activeKey } = get();
    const updated = updateTurn(turnId, (entry) => ({
      ...entry,
      ...change,
      blocks: settleTools(entry.blocks),
      finishedAt: new Date().toISOString(),
    }));
    if (updated) {
      set({ activeKey: null, activeTurnId: null, approval: null });
      cancelRequested = false;
      // The first turn stores a new session: the sidebar should list it.
      void workspace.getState().refreshSessions();
      void workspace.getState().refreshContext();
      const finished = get().entries.find((entry) => entry.key === activeKey);
      if (finished?.kind === 'assistant' && finished.phase === 'completed') {
        void openAskedChat(finished);
      }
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
      approval: null,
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
    api.on('turn.thinking', (event) => {
      changeBlocks(event, (blocks) => appendText(blocks, 'thinking', event.text));
    }),
    api.on('turn.content', (event) => {
      changeBlocks(event, (blocks) => appendText(blocks, 'text', event.text));
    }),
    api.on('turn.toolCall', (event) => {
      const { callId, name, arguments: args } = event;
      const agent = name === AGENT_TOOL ? { agent: { blocks: [], writer: null } } : {};
      changeBlocks(event, (blocks) =>
        appendToolCall(blocks, { callId, name, arguments: args, ...agent }),
      );
    }),
    api.on('turn.toolResult', (event) => {
      changeBlocks(event, (blocks) =>
        applyToolResult(blocks, event.callId, event.name, outcomeOf(event)),
      );
    }),
    api.on('turn.agentWaiting', ({ turnId, subagentId, writer }) => {
      updateTurn(turnId, (entry) => ({
        ...entry,
        blocks: changeAgent(entry.blocks, subagentId, (work) => ({
          ...work,
          writer: writer ?? null,
        })),
      }));
    }),
    api.on('turn.complete', ({ turnId, status, durationMs }) => {
      finishTurn(turnId, { phase: status, durationMs });
    }),
    api.on('turn.error', ({ turnId, message }) => {
      finishTurn(turnId, { phase: 'failed', error: message });
    }),
    api.on('approval.requested', (approval) => {
      if (updateTurn(approval.turnId, (entry) => entry)) {
        set({ approval });
      }
    }),
    api.on('session.modeChanged', ({ mode }) => {
      const { session } = workspace.getState();
      if (session !== null) {
        workspace.setState({ session: { ...session, mode } });
      }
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
