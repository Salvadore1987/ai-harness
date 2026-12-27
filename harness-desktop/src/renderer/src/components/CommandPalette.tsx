import { Search } from 'lucide-react';
import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { filterPalette, type PaletteEntry } from '../lib/palette';
import { sidebarSessions } from '../lib/sessions';
import { relativeTime } from '../lib/time';
import {
  agents,
  chat,
  commands,
  exporter,
  skills,
  useSkills,
  useWorkspace,
  workspace,
} from '../store';
import { isChatSession, rightPanelShown } from '../store/workspace';

const isMac = navigator.userAgent.includes('Macintosh');

/** Builds the palette entries: commands, skills of the session, projects, listed sessions. */
function usePaletteEntries(): PaletteEntry[] {
  const sessionSkills = useSkills((state) => state.skills);
  const projectCwd = useWorkspace((state) =>
    state.session === null || isChatSession(state) ? null : state.session.cwd,
  );
  const prefs = useWorkspace((state) => state.prefs);
  const panelShown = useWorkspace(rightPanelShown);
  const sessionsByCwd = useWorkspace((state) => state.sessionsByCwd);
  const chatsDirectory = useWorkspace((state) => state.chatsDirectory);
  const connected = useWorkspace((state) => state.connected);
  const sessionId = useWorkspace((state) => state.session?.sessionId ?? null);

  return useMemo(() => {
    const actions = workspace.getState();
    const entries: PaletteEntry[] = [
      {
        id: 'new-chat',
        group: 'Команды',
        label: 'Новый чат',
        hint: isMac ? '⌘N' : 'Ctrl+N',
        keywords: 'новая сессия /new',
        run: () => void actions.newChat(),
      },
      {
        id: 'add-project',
        group: 'Команды',
        label: 'Добавить папку проекта',
        run: () => void actions.addProject(),
      },
    ];
    if (connected && sessionId !== null) {
      entries.push({
        id: 'export',
        group: 'Команды',
        label: 'Экспорт сессии…',
        hint: isMac ? '⌘⇧E' : 'Ctrl+Shift+E',
        keywords: 'export markdown pdf выгрузить /export',
        run: () => void exporter.getState().openCurrent(),
      });
    }
    if (connected && projectCwd !== null) {
      entries.push({
        id: 'init',
        group: 'Команды',
        label: 'Инициализировать проект (INIT.md)',
        hint: '/init',
        keywords: 'init правила rules',
        run: () => void commands.initProject(projectCwd),
      });
    }
    if (connected) {
      entries.push({
        id: 'agents',
        group: 'Команды',
        label: 'Агенты',
        keywords: 'agents агенты создать импортировать роль',
        run: () => void agents.getState().show(),
      });
      entries.push({
        id: 'purge',
        group: 'Команды',
        label:
          prefs.activeProject === null ? 'Удалить старые чаты' : 'Удалить старые сессии проекта',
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
        id: 'skills-settings',
        group: 'Команды',
        label: 'Навыки: список и папки',
        keywords: 'skills навыки настройки skill.md',
        run: () => actions.setSettingsOpen(true, 'skills'),
      },
      {
        id: 'toggle-panel',
        group: 'Команды',
        label: panelShown ? 'Скрыть правую панель' : 'Показать правую панель',
        hint: isMac ? '⌘B' : 'Ctrl+B',
        keywords: 'панель результаты контекст',
        run: () => actions.toggleRightPanel(),
      },
      {
        id: 'toggle-sidebar',
        group: 'Команды',
        label: prefs.layout.leftVisible ? 'Скрыть боковую панель' : 'Показать боковую панель',
        hint: isMac ? '⌘\\' : 'Ctrl+\\',
        keywords: 'панель чаты проекты боковая',
        run: () => actions.toggleLeftPanel(),
      },
    );
    entries.push({
      id: 'restart',
      group: 'Команды',
      label: 'Перезапустить harness',
      keywords: 'restart процесс',
      run: () => void window.harness.restart(),
    });
    if (connected && sessionId !== null) {
      for (const skill of sessionSkills) {
        entries.push({
          id: `skill:${skill.name}`,
          group: 'Навыки',
          label: `/${skill.name}`,
          detail: skill.description,
          hint: skill.source === 'project' ? 'проект' : 'общий',
          keywords: 'skill',
          run: () => void chat.getState().send('', skill.name),
        });
      }
    }
    for (const project of prefs.projects) {
      entries.push({
        id: `project:${project.path}`,
        group: 'Проекты',
        label: `Новая сессия в ${project.name}`,
        keywords: project.path,
        run: () => void actions.newProjectSession(project.path),
      });
    }
    const groups = sidebarSessions(
      sessionsByCwd,
      prefs.pinned,
      prefs.titles,
      chatsDirectory,
      prefs.projects,
    );
    const listed = [...groups.pinned, ...groups.chats, ...Object.values(groups.projects).flat()];
    for (const session of listed) {
      const when = relativeTime(session.createdAt);
      entries.push({
        id: `session:${session.cwd}:${session.sessionId}`,
        group: 'Сессии',
        label: session.title,
        hint: session.project === null ? when : `${session.project} · ${when}`,
        keywords: session.project ?? 'чат',
        run: () => void actions.resumeSession(session.sessionId, session.cwd),
      });
    }
    return entries;
  }, [
    prefs,
    panelShown,
    sessionsByCwd,
    chatsDirectory,
    connected,
    sessionId,
    sessionSkills,
    projectCwd,
  ]);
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
    // A skill added on disk since the last list shows up.
    void skills.getState().refresh();
  }, []);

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
        className="flex max-h-[60vh] w-full max-w-xl flex-col self-start overflow-hidden rounded-xl border border-border-strong bg-raised shadow-2xl shadow-black/50"
      >
        <div className="flex items-center gap-2.5 border-b border-border px-3.5 py-3">
          <Search size={16} className="flex-none text-subtle" aria-hidden="true" />
          <input
            autoFocus
            role="combobox"
            aria-expanded="true"
            aria-controls="palette-results"
            aria-activedescendant={activeId}
            aria-label="Поиск сессий и команд"
            placeholder="Сессия, проект, команда или навык…"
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
          className="thin-scroll flex-1 overflow-y-auto p-2 text-sm"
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
                    index === selected ? 'bg-active' : ''
                  }`}
                >
                  <span className="flex min-w-0 flex-1 flex-col">
                    <span className={`truncate ${entry.group === 'Навыки' ? 'font-mono' : ''}`}>
                      {entry.label}
                    </span>
                    {entry.detail !== undefined && (
                      <span className="truncate text-xs text-subtle" title={entry.detail}>
                        {entry.detail}
                      </span>
                    )}
                  </span>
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
        <div className="flex gap-4 border-t border-border px-3.5 py-2 text-xs text-subtle">
          <span>↑↓ выбор</span>
          <span>Enter выполнить</span>
          <span>Esc закрыть</span>
        </div>
      </div>
    </div>
  );
}
