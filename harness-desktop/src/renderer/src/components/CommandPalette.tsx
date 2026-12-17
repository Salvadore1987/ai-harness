import { Search } from 'lucide-react';
import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { filterPalette, type PaletteEntry } from '../lib/palette';
import { sidebarSessions } from '../lib/sessions';
import { relativeTime } from '../lib/time';
import { useWorkspace, workspace } from '../store';

const isMac = navigator.userAgent.includes('Macintosh');

/** Builds the palette entries from the workspace: commands, projects, sessions of the project. */
function usePaletteEntries(): PaletteEntry[] {
  const prefs = useWorkspace((state) => state.prefs);
  const sessions = useWorkspace((state) => state.sessions);
  const connected = useWorkspace((state) => state.connected);

  return useMemo(() => {
    const actions = workspace.getState();
    const entries: PaletteEntry[] = [
      {
        id: 'new-session',
        group: 'Команды',
        label: 'Новая сессия',
        hint: isMac ? '⌘N' : 'Ctrl+N',
        keywords: '/new',
        run: () => void actions.newSession(),
      },
      {
        id: 'add-project',
        group: 'Команды',
        label: 'Добавить папку проекта',
        run: () => void actions.addProject(),
      },
    ];
    if (connected && prefs.activeProject !== null) {
      entries.push({
        id: 'purge',
        group: 'Команды',
        label: 'Удалить старые сессии проекта',
        hint: '/purge',
        keywords: 'purge очистить',
        run: () => actions.requestPurge(),
      });
    }
    entries.push(
      {
        id: 'settings',
        group: 'Команды',
        label: 'Настройки',
        hint: isMac ? '⌘,' : 'Ctrl+,',
        keywords: 'settings бинарник провайдер',
        run: () => actions.setSettingsOpen(true),
      },
      {
        id: 'toggle-panel',
        group: 'Команды',
        label: prefs.layout.rightVisible ? 'Скрыть правую панель' : 'Показать правую панель',
        hint: isMac ? '⌘B' : 'Ctrl+B',
        keywords: 'панель результаты контекст',
        run: () => actions.toggleRightPanel(),
      },
    );
    entries.push({
      id: 'restart',
      group: 'Команды',
      label: 'Перезапустить harness',
      keywords: 'restart процесс',
      run: () => void window.harness.restart(),
    });
    for (const project of prefs.projects) {
      if (project.path !== prefs.activeProject) {
        entries.push({
          id: `project:${project.path}`,
          group: 'Проекты',
          label: project.name,
          hint: 'открыть',
          keywords: project.path,
          run: () => void actions.selectProject(project.path),
        });
      }
    }
    const { pinned, recents } = sidebarSessions(
      sessions,
      prefs.pinned,
      prefs.titles,
      prefs.activeProject,
    );
    for (const session of [...pinned, ...recents]) {
      entries.push({
        id: `session:${session.sessionId}`,
        group: 'Сессии',
        label: session.title,
        hint: relativeTime(session.createdAt),
        run: () => void actions.resumeSession(session.sessionId),
      });
    }
    return entries;
  }, [prefs, sessions, connected]);
}

export function CommandPalette() {
  const open = useWorkspace((state) => state.paletteOpen);
  return open ? <PaletteDialog /> : null;
}

function PaletteDialog() {
  const entries = usePaletteEntries();
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState(0);
  const list = useRef<HTMLUListElement>(null);
  const results = useMemo(() => filterPalette(entries, query), [entries, query]);
  const close = () => workspace.getState().setPaletteOpen(false);

  useEffect(() => {
    list.current
      ?.querySelector(`[data-index="${String(selected)}"]`)
      ?.scrollIntoView({ block: 'nearest' });
  }, [selected]);

  const runEntry = (entry: PaletteEntry | undefined) => {
    if (entry !== undefined) {
      close();
      entry.run();
    }
  };

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key === 'Escape') {
      event.preventDefault();
      close();
    } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (results.length > 0) {
        const step = event.key === 'ArrowDown' ? 1 : -1;
        setSelected((selected + step + results.length) % results.length);
      }
    } else if (event.key === 'Enter') {
      event.preventDefault();
      runEntry(results[selected]);
    }
  };

  const activeId = results[selected] === undefined ? undefined : `palette-${String(selected)}`;

  return (
    <div
      className="fixed inset-0 z-40 flex justify-center bg-black/40 pt-[12vh]"
      onPointerDown={(event) => {
        if (event.target === event.currentTarget) {
          close();
        }
      }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Поиск и команды"
        onKeyDown={onKeyDown}
        className="flex max-h-[60vh] w-full max-w-xl flex-col self-start overflow-hidden rounded-[14px] border border-border-strong bg-raised shadow-2xl shadow-black/50"
      >
        <div className="flex items-center gap-2.5 border-b border-[#2f2f2f] px-3.5 py-3">
          <Search size={16} className="flex-none text-subtle" aria-hidden="true" />
          <input
            autoFocus
            role="combobox"
            aria-expanded="true"
            aria-controls="palette-results"
            aria-activedescendant={activeId}
            aria-label="Поиск сессий и команд"
            placeholder="Сессия, проект или команда…"
            value={query}
            onChange={(event) => {
              setQuery(event.target.value);
              setSelected(0);
            }}
            className="flex-1 bg-transparent text-fg outline-none placeholder:text-muted"
          />
        </div>
        <ul
          ref={list}
          id="palette-results"
          role="listbox"
          aria-label="Результаты"
          className="thin-scroll flex-1 overflow-y-auto p-2 text-[13.5px]"
        >
          {results.length === 0 && <li className="px-2 py-3 text-muted">Ничего не найдено</li>}
          {results.map((entry, index) => {
            const groupStart = index === 0 || results[index - 1]?.group !== entry.group;
            return (
              <li key={entry.id} role="presentation">
                {groupStart && (
                  <div
                    className={`px-2 pb-1 text-xs text-muted ${index === 0 ? 'pt-1' : 'pt-2'}`}
                    role="presentation"
                  >
                    {entry.group}
                  </div>
                )}
                <div
                  id={`palette-${String(index)}`}
                  data-index={index}
                  role="option"
                  aria-selected={index === selected}
                  onPointerMove={() => setSelected(index)}
                  onClick={() => runEntry(entry)}
                  className={`flex cursor-default items-center gap-2.5 rounded-lg px-2 py-[7px] ${
                    index === selected ? 'bg-[#2f2f2f]' : ''
                  }`}
                >
                  <span className="min-w-0 flex-1 truncate">{entry.label}</span>
                  {entry.hint !== undefined && (
                    <span
                      className={`flex-none text-xs text-subtle ${entry.hint.startsWith('/') ? 'font-mono' : ''}`}
                    >
                      {entry.hint}
                    </span>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
        <div className="flex gap-4 border-t border-[#2f2f2f] px-3.5 py-2 text-xs text-subtle">
          <span>↑↓ выбор</span>
          <span>Enter выполнить</span>
          <span>Esc закрыть</span>
        </div>
      </div>
    </div>
  );
}
