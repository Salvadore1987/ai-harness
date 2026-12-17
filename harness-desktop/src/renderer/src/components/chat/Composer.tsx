import { ArrowUp, Square } from 'lucide-react';
import { useState, type KeyboardEvent } from 'react';
import { chat, useChat, useWorkspace } from '../../store';

/**
 * Message field: Enter sends, Shift+Enter breaks the line; while a turn runs the button stops
 * it. Mentions, the `/` menu and the selectors come with the full composer.
 */
export function Composer() {
  const [text, setText] = useState('');
  const running = useChat((state) => state.activeKey !== null);
  const ready = useWorkspace((state) => state.connected && state.session !== null);
  const busy = useWorkspace((state) => state.busy);
  const canSend = ready && !busy && !running && text.trim() !== '';

  const send = () => {
    if (!canSend) {
      return;
    }
    void chat.getState().send(text);
    setText('');
  };

  const onKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      send();
    }
  };

  return (
    <div className="mx-auto w-full max-w-3xl flex-none px-6 pb-5">
      <div className="flex items-end gap-2 rounded-2xl border border-border-strong bg-raised py-2 pr-2 pl-3.5 focus-within:border-[#4a4a4a]">
        <textarea
          aria-label="Сообщение"
          placeholder={ready ? 'Ответить…' : 'Нет активной сессии'}
          disabled={!ready}
          value={text}
          rows={1}
          onChange={(event) => setText(event.target.value)}
          onKeyDown={onKeyDown}
          className="thin-scroll field-sizing-content max-h-60 min-h-8 flex-1 resize-none bg-transparent py-1.5 leading-relaxed text-fg outline-none placeholder:text-muted"
        />
        {running ? (
          <button
            type="button"
            aria-label="Остановить ход"
            title="Остановить"
            onClick={() => void chat.getState().cancel()}
            className="grid size-8 flex-none place-items-center rounded-[9px] bg-fg text-surface hover:bg-white"
          >
            <Square size={12} aria-hidden="true" fill="currentColor" />
          </button>
        ) : (
          <button
            type="button"
            aria-label="Отправить"
            title="Отправить"
            disabled={!canSend}
            onClick={send}
            className="grid size-8 flex-none place-items-center rounded-[9px] bg-accent text-surface hover:bg-[#ebb574] disabled:bg-[#3a3a3a] disabled:text-muted"
          >
            <ArrowUp size={16} aria-hidden="true" />
          </button>
        )}
      </div>
    </div>
  );
}
