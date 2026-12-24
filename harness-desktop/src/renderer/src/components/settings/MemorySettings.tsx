import { Check, FileDown, Pencil, Plus, Trash2, X } from 'lucide-react';
import { useEffect, useMemo, useRef, useState } from 'react';
import type { MemoryEntry } from '@shared/protocol';
import { memory, useMemory, useWorkspace, workspace } from '../../store';
import { memoryGroups, type MemoryGroup } from '../../store/memory';
import { Switch } from '../Switch';

const dates = new Intl.DateTimeFormat('ru-RU', { dateStyle: 'medium' });

/** «Память» of the settings: the global switch, the entries by scope and the export. */
export function MemorySettings() {
  const enabled = useWorkspace((state) => state.prefs.memoryEnabled);
  const projects = useWorkspace((state) => state.prefs.projects);
  const connected = useWorkspace((state) => state.connected);
  const entries = useMemory((state) => state.entries);
  const loaded = useMemory((state) => state.loaded);
  const busy = useMemory((state) => state.busy);
  const error = useMemory((state) => state.error);
  const savedPath = useMemory((state) => state.savedPath);

  useEffect(() => {
    if (connected) {
      void memory.getState().refresh();
    }
  }, [connected]);

  // Projects without entries are listed too, so a fact can be added to them.
  const groups = useMemo(() => {
    const listed = memoryGroups(entries, projects);
    const empty = projects
      .filter((project) => !listed.some((group) => group.project === project.path && !group.agent))
      .map(({ path, name }) => ({ project: path, agent: null, label: name, entries: [] }));
    return [
      ...listed.filter((group) => group.agent === null),
      ...empty,
      ...listed.filter((group) => group.agent !== null),
    ];
  }, [entries, projects]);

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-1">
        <Switch
          label="Использовать память в новых сессиях"
          checked={enabled}
          onChange={(next) => void workspace.getState().setMemoryDefault(next)}
        />
        <span className="text-[12px] text-muted">
          Модель видит эти факты в каждом ходе и сама сохраняет новые. В открытой сессии память
          переключается в шапке или на вкладке «Контекст».
        </span>
      </div>

      {error !== null && (
        <p role="alert" className="flex items-start gap-2 text-[12.5px] text-danger">
          <span className="flex-1">{error}</span>
          <button
            type="button"
            aria-label="Скрыть ошибку"
            onClick={() => memory.getState().dismissError()}
            className="text-muted hover:text-fg"
          >
            <X size={14} aria-hidden="true" />
          </button>
        </p>
      )}

      {!loaded ? (
        <p className="text-[12.5px] text-muted">{connected ? 'Загрузка…' : 'Harness не запущен'}</p>
      ) : (
        groups.map((group) => (
          <MemoryGroupView
            key={`${group.agent ?? ''}:${group.project ?? ''}`}
            group={group}
            disabled={busy}
          />
        ))
      )}

      <div className="flex flex-col gap-1.5 border-t border-border pt-3">
        <div className="flex items-center gap-2">
          <span className="flex-1 text-xs text-subtle">Экспорт всей памяти</span>
          <button
            type="button"
            disabled={busy || !loaded}
            onClick={() => void memory.getState().exportMarkdown()}
            className="flex h-8 items-center gap-1.5 rounded-lg border border-border-strong px-2.5 text-[12.5px] hover:bg-active disabled:opacity-50"
          >
            <FileDown size={14} aria-hidden="true" />
            Markdown
          </button>
        </div>
        {savedPath !== null && (
          <span role="status" className="break-all text-[12px] text-ok">
            Сохранено: {savedPath}
          </span>
        )}
      </div>
    </div>
  );
}

function MemoryGroupView({ group, disabled }: { group: MemoryGroup; disabled: boolean }) {
  const [draft, setDraft] = useState('');
  const input = useRef<HTMLInputElement>(null);
  const add = async () => {
    const text = draft.trim();
    if (text !== '' && (await memory.getState().add(text, group.project)) !== null) {
      setDraft('');
    }
    // The button is disabled while saving: focus goes back to the field, so Esc still closes.
    input.current?.focus();
  };
  return (
    <section className="flex flex-col gap-1.5" aria-label={`Память: ${group.label}`}>
      <h3 className="flex items-baseline gap-2 text-xs text-subtle">
        <span className="font-medium text-fg-soft">{group.label}</span>
        {group.project !== null && (
          <span className="truncate font-mono text-[11px] text-muted" title={group.project}>
            {group.project}
          </span>
        )}
      </h3>
      {group.entries.length === 0 && <p className="text-[12.5px] text-muted">Записей нет</p>}
      <ul className="flex flex-col gap-1">
        {group.entries.map((entry) => (
          <MemoryRow key={entry.id} entry={entry} disabled={disabled} />
        ))}
      </ul>
      {/* Only the agent itself adds to its memory; a person corrects it. */}
      {group.agent === null && (
        <form
          className="flex gap-2"
          onSubmit={(event) => {
            event.preventDefault();
            void add();
          }}
        >
          <input
            ref={input}
            value={draft}
            onChange={(event) => setDraft(event.target.value)}
            placeholder={group.project === null ? 'Новый общий факт' : 'Новый факт проекта'}
            aria-label={`Новый факт: ${group.label}`}
            className="min-w-0 flex-1 rounded-lg border border-border-strong bg-[#1b1b1b] px-2.5 py-1.5 text-[12.5px] text-fg outline-none focus:border-muted"
          />
          <button
            type="submit"
            aria-label={`Добавить: ${group.label}`}
            disabled={disabled || draft.trim() === ''}
            className="grid size-8 flex-none place-items-center rounded-lg border border-border-strong hover:bg-active disabled:opacity-50"
          >
            <Plus size={14} aria-hidden="true" />
          </button>
        </form>
      )}
    </section>
  );
}

function MemoryRow({ entry, disabled }: { entry: MemoryEntry; disabled: boolean }) {
  const [editing, setEditing] = useState<string | null>(null);
  const save = async () => {
    const text = (editing ?? '').trim();
    if (text === '' || text === entry.text) {
      setEditing(null);
      return;
    }
    if ((await memory.getState().update(entry.id, text)) !== null) {
      setEditing(null);
    }
  };
  const iconButton =
    'grid size-7 flex-none place-items-center rounded-md text-muted hover:bg-active hover:text-fg disabled:opacity-50';

  if (editing !== null) {
    return (
      <li>
        <form
          className="flex items-center gap-1.5"
          onSubmit={(event) => {
            event.preventDefault();
            void save();
          }}
        >
          <input
            autoFocus
            value={editing}
            onChange={(event) => setEditing(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Escape') {
                event.preventDefault();
                event.stopPropagation();
                setEditing(null);
              }
            }}
            aria-label={`Текст записи ${entry.shortId}`}
            className="min-w-0 flex-1 rounded-lg border border-muted bg-[#1b1b1b] px-2.5 py-1.5 text-[12.5px] text-fg outline-none"
          />
          <button type="submit" aria-label="Сохранить" disabled={disabled} className={iconButton}>
            <Check size={14} aria-hidden="true" />
          </button>
          <button
            type="button"
            aria-label="Отменить"
            onClick={() => setEditing(null)}
            className={iconButton}
          >
            <X size={14} aria-hidden="true" />
          </button>
        </form>
      </li>
    );
  }
  return (
    <li className="group flex items-start gap-2 rounded-lg px-2 py-1.5 hover:bg-[#1b1b1b]">
      <span className="min-w-0 flex-1 text-[12.5px]">
        <span className="break-words">{entry.text}</span>
        <span className="block font-mono text-[11px] text-muted">
          {entry.shortId} · {dates.format(new Date(entry.updatedAt))}
        </span>
      </span>
      <button
        type="button"
        aria-label={`Править ${entry.shortId}`}
        disabled={disabled}
        onClick={() => setEditing(entry.text)}
        className={iconButton}
      >
        <Pencil size={13} aria-hidden="true" />
      </button>
      <button
        type="button"
        aria-label={`Удалить ${entry.shortId}`}
        disabled={disabled}
        onClick={() => void memory.getState().remove(entry.id)}
        className={`${iconButton} hover:text-danger`}
      >
        <Trash2 size={13} aria-hidden="true" />
      </button>
    </li>
  );
}
