import { ArrowDown, X } from 'lucide-react';
import { useEffect } from 'react';
import { lastAssistantKey } from '../../lib/chat';
import { useStickToBottom } from '../../hooks/useStickToBottom';
import { chat, useChat } from '../../store';
import { HarnessMark } from '../HarnessMark';
import { AssistantMessage } from './AssistantMessage';
import { CompactionNotice } from './CompactionNotice';
import { InfoNotice } from './InfoNotice';
import { UserMessage } from './UserMessage';

interface ChatViewProps {
  /** Line under the empty state: project, model, provider. */
  intro: React.ReactNode;
}

/** The feed of the current session with auto-scroll and the «вниз» button. */
export function ChatView({ intro }: ChatViewProps) {
  const entries = useChat((state) => state.entries);
  const loading = useChat((state) => state.loading);
  const sessionId = useChat((state) => state.sessionId);
  const activeKey = useChat((state) => state.activeKey);
  const notice = useChat((state) => state.notice);
  const { scrollRef, contentRef, atBottom, scrollToBottom } = useStickToBottom();

  // A new session and a new request start at the bottom.
  const lastUser = entries.findLast((entry) => entry.kind === 'user')?.key;
  useEffect(() => {
    scrollToBottom();
  }, [sessionId, lastUser, scrollToBottom]);

  const saveKey = lastAssistantKey(entries);
  const turnRunning = activeKey !== null;

  return (
    <div className="relative min-h-0 flex-1">
      <div ref={scrollRef} className="thin-scroll h-full overflow-y-auto [scrollbar-gutter:stable]">
        <div ref={contentRef} className="mx-auto flex max-w-3xl flex-col gap-5 px-6 py-6">
          {entries.length === 0 && !loading && (
            <div className="flex min-h-[50vh] flex-col items-center justify-center gap-3.5 text-center">
              <HarnessMark size={40} />
              <h2 className="text-[26px] font-semibold">С чего начнём?</h2>
              <p className="max-w-sm text-subtle">{intro}</p>
            </div>
          )}
          {entries.map((entry) => {
            switch (entry.kind) {
              case 'user':
                return <UserMessage key={entry.key} entry={entry} />;
              case 'compaction':
                return <CompactionNotice key={entry.key} entry={entry} />;
              case 'info':
                return <InfoNotice key={entry.key} entry={entry} />;
              case 'assistant':
                return (
                  <AssistantMessage
                    key={entry.key}
                    entry={entry}
                    turnRunning={turnRunning}
                    canSave={entry.key === saveKey}
                  />
                );
            }
          })}
          {loading && (
            <p className="text-center text-xs text-muted" role="status">
              Загрузка истории…
            </p>
          )}
        </div>
      </div>

      {notice !== null && (
        <div
          role={notice.tone === 'error' ? 'alert' : 'status'}
          className={`absolute inset-x-0 bottom-3 mx-auto flex w-fit max-w-[90%] items-center gap-2 rounded-lg border px-3 py-1.5 text-[13px] shadow-lg ${
            notice.tone === 'error'
              ? 'border-danger/40 bg-danger-soft text-danger'
              : 'border-border-strong bg-raised text-fg-soft'
          }`}
        >
          <span className="min-w-0 break-words">{notice.text}</span>
          <button
            type="button"
            aria-label="Скрыть"
            onClick={() => chat.getState().dismissNotice()}
            className="grid size-7 flex-none place-items-center rounded-md hover:bg-hover"
          >
            <X size={13} aria-hidden="true" />
          </button>
        </div>
      )}

      {!atBottom && notice === null && (
        <button
          type="button"
          aria-label="Прокрутить вниз"
          title="Вниз"
          onClick={scrollToBottom}
          className="absolute bottom-3 left-1/2 grid size-8 -translate-x-1/2 place-items-center rounded-full border border-border-strong bg-raised text-subtle shadow-lg hover:text-fg"
        >
          <ArrowDown size={15} aria-hidden="true" />
        </button>
      )}
    </div>
  );
}
