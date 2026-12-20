import { Brain, FileDown, Library, Pencil, Pin, PinOff, Trash2 } from 'lucide-react';
import { useRef, useState, type KeyboardEvent } from 'react';
import type { SessionItem } from '../lib/sessions';
import { relativeTime } from '../lib/time';
import { RowMenu } from './RowMenu';

interface SessionRowProps {
  session: SessionItem;
  /** Shows the project of a project session: «Закреплённые» mixes chats and projects. */
  showProject?: boolean;
  active: boolean;
  onOpen: () => void;
  onTogglePin: () => void;
  onRename: (title: string) => void;
  onExport: () => void;
  /** Asks the model to save the lasting facts of the session with `memory_save`. */
  onRemember: () => void;
  /** Saves the conversation to the knowledge base. */
  onAddToKnowledge: () => void;
  onDelete: () => void;
}

/** Session of a sidebar list: provider badge, title, `…` menu, inline rename. */
export function SessionRow({
  session,
  showProject = false,
  active,
  onOpen,
  onTogglePin,
  onRename,
  onExport,
  onRemember,
  onAddToKnowledge,
  onDelete,
}: SessionRowProps) {
  const [editing, setEditing] = useState(false);
  // Enter or Escape ends the edit; the blur that follows must not apply it again.
  const finished = useRef(false);
  const ollama = session.provider === 'ollama';
  const project = showProject ? session.project : null;

  const startEdit = () => {
    finished.current = false;
    setEditing(true);
  };
  const finishEdit = (value: string | null) => {
    if (finished.current) {
      return;
    }
    finished.current = true;
    setEditing(false);
    if (value !== null && value.trim() !== session.title) {
      onRename(value);
    }
  };
  const onEditKey = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter') {
      finishEdit(event.currentTarget.value);
    } else if (event.key === 'Escape') {
      event.stopPropagation();
      finishEdit(null);
    }
  };

  return (
    <div
      className={`group flex min-h-8 items-center gap-2.5 rounded-lg pr-1.5 pl-2.5 ${
        active ? 'bg-active text-fg' : 'text-fg-soft hover:bg-hover'
      }`}
    >
      <span
        title={session.provider}
        aria-label={session.provider}
        className={`grid size-[18px] flex-none place-items-center rounded-[5px] bg-active text-[10px] font-bold ${
          ollama ? 'text-ollama' : 'text-accent'
        }`}
      >
        {session.provider.charAt(0).toUpperCase()}
      </span>
      {editing ? (
        <input
          autoFocus
          aria-label="Название сессии"
          defaultValue={session.title}
          onKeyDown={onEditKey}
          onBlur={(event) => finishEdit(event.currentTarget.value)}
          onFocus={(event) => event.currentTarget.select()}
          className="min-w-0 flex-1 rounded border border-accent/60 bg-sidebar px-1.5 py-0.5 text-[13px] text-fg outline-none"
        />
      ) : (
        <button
          type="button"
          onClick={onOpen}
          aria-current={active ? 'true' : undefined}
          title={[session.title, project, relativeTime(session.createdAt)]
            .filter((part) => part !== null)
            .join(' · ')}
          className="flex min-w-0 flex-1 items-baseline gap-1.5 py-1.5 text-left"
        >
          <span className="truncate">{session.title}</span>
          {project !== null && (
            <span className="max-w-[45%] flex-none truncate text-xs text-muted">{project}</span>
          )}
        </button>
      )}
      {!editing && (
        <RowMenu
          label={`Действия с сессией «${session.title}»`}
          alwaysVisible={active}
          items={[
            {
              label: session.pinned ? 'Открепить' : 'Закрепить',
              icon: session.pinned ? <PinOff size={14} /> : <Pin size={14} />,
              onSelect: onTogglePin,
            },
            {
              label: 'Переименовать',
              icon: <Pencil size={14} />,
              onSelect: startEdit,
            },
            { label: 'Запомнить', icon: <Brain size={14} />, onSelect: onRemember },
            {
              label: 'Добавить в базу знаний',
              icon: <Library size={14} />,
              onSelect: onAddToKnowledge,
            },
            { label: 'Экспорт…', icon: <FileDown size={14} />, onSelect: onExport },
            { label: 'Удалить', icon: <Trash2 size={14} />, danger: true, onSelect: onDelete },
          ]}
        />
      )}
    </div>
  );
}
