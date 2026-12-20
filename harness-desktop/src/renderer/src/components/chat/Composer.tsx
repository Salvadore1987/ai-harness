import { ArrowUp, Brain, Plus, ShieldExclamationPoint, Square } from 'lucide-react';
import {
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
  type ChangeEvent,
  type KeyboardEvent,
} from 'react';
import type { Mode, Provider, SkillSummary } from '@shared/protocol';
import { useFolderEntries } from '../../hooks/useFolderEntries';
import { shortModelName } from '../../lib/models';
import { completeMention, insertMentions, matchEntries, mentionAt } from '../../lib/mention';
import {
  matchCommands,
  matchSkills,
  parseSlash,
  slashPrefix,
  type SlashCommand,
} from '../../lib/slash';
import { chat, commands, skills, useChat, useSkills, useWorkspace, workspace } from '../../store';
import { isChatSession } from '../../store/workspace';
import { ApprovalCard } from './ApprovalCard';
import { ContextRing } from './ContextRing';
import { Selector, type SelectorOption } from './Selector';
import { SuggestionMenu, type Suggestion } from './SuggestionMenu';

const MAX_FILE_SUGGESTIONS = 60;

/** A line of the `/` menu: a built-in command or a skill of the session. */
type SlashItem =
  { type: 'command'; command: SlashCommand } | { type: 'skill'; skill: SkillSummary };

const SOURCE_LABEL: Readonly<Record<SkillSummary['source'], string>> = {
  global: 'общий',
  project: 'проект',
};

/**
 * Message field with the toolbar. Enter sends, Shift+Enter breaks the line, Esc stops a running
 * turn; `/` opens the commands and the skills, `@` completes project files, `+` attaches files.
 * Below the field:
 * mode, thinking, provider, model and the context ring. A chat has no project: no files, no mode.
 */
export function Composer() {
  const [text, setText] = useState('');
  const [caret, setCaret] = useState(0);
  const [highlight, setHighlight] = useState({ key: '', index: 0 });
  // Text at which Esc closed the menu: it stays closed until the text changes.
  const [dismissedAt, setDismissedAt] = useState<string | null>(null);
  const field = useRef<HTMLTextAreaElement>(null);
  const pendingCaret = useRef<number | null>(null);
  const menuId = useId();

  const running = useChat((state) => state.activeKey !== null);
  const session = useWorkspace((state) => state.session);
  const connected = useWorkspace((state) => state.connected);
  const busy = useWorkspace((state) => state.busy);
  const inChat = useWorkspace(isChatSession);
  const ready = connected && session !== null;
  const idle = ready && !busy && !running;
  const command = parseSlash(text);
  const canSubmit = idle && text.trim() !== '';

  // Suggestions: `/name` at the start of the message, otherwise the `@path` at the caret.
  const slash = slashPrefix(text);
  const mention = slash === null && session !== null && !inChat ? mentionAt(text, caret) : null;
  const listingKey =
    mention === null ? null : `${session?.cwd ?? ''}|${String(mention.start)}|${mention.parent}`;
  const folderEntries = useFolderEntries(session?.cwd ?? null, mention?.parent ?? null, listingKey);

  const sessionSkills = useSkills((state) => state.skills);
  const slashOpen = slash !== null;
  useEffect(() => {
    // A skill folder added on disk shows up the next time the menu opens.
    if (slashOpen) {
      void skills.getState().refresh();
    }
  }, [slashOpen]);
  const commandItems: SlashItem[] =
    slash === null
      ? []
      : [
          ...matchCommands(slash).map((command) => ({ type: 'command' as const, command })),
          ...matchSkills(slash, sessionSkills).map((skill) => ({ type: 'skill' as const, skill })),
        ];
  const fileItems =
    mention === null || folderEntries === null
      ? []
      : matchEntries(folderEntries, mention.prefix).slice(0, MAX_FILE_SUGGESTIONS);
  const suggestions: Suggestion[] =
    slash !== null
      ? commandItems.map((item) =>
          item.type === 'command'
            ? {
                id: item.command.name,
                icon: 'command',
                label: item.command.name,
                detail: item.command.args,
                hint: item.command.description,
              }
            : {
                id: `skill:${item.skill.name}`,
                icon: 'skill',
                label: `/${item.skill.name}`,
                detail: '[аргументы]',
                hint: item.skill.description,
                badge: SOURCE_LABEL[item.skill.source],
              },
        )
      : fileItems.map((entry) => ({
          id: entry.name,
          icon: entry.directory ? 'folder' : 'file',
          label: `${entry.name}${entry.directory ? '/' : ''}`,
        }));
  const menuKey = slash ?? (mention === null ? '' : `@${mention.parent}${mention.prefix}`);
  const menuOpen = suggestions.length > 0 && dismissedAt !== text;
  const active = highlight.key === menuKey ? Math.min(highlight.index, suggestions.length - 1) : 0;

  useLayoutEffect(() => {
    if (pendingCaret.current !== null && field.current !== null) {
      field.current.setSelectionRange(pendingCaret.current, pendingCaret.current);
      pendingCaret.current = null;
    }
  });

  const edit = (next: string, nextCaret: number) => {
    setText(next);
    setCaret(nextCaret);
    pendingCaret.current = nextCaret;
    field.current?.focus();
  };

  const submit = () => {
    if (!canSubmit) {
      return;
    }
    setText('');
    setCaret(0);
    if (command !== null) {
      void commands.run(command);
    } else {
      void chat.getState().send(text);
    }
  };

  const pickCommand = (item: SlashCommand) => {
    if (item.args === '') {
      // Nothing to add: run it at once, as Enter would.
      if (idle) {
        setText('');
        setCaret(0);
        void commands.run({ name: item.name, argument: '' });
      }
      return;
    }
    const next = `${item.name} `;
    edit(next, next.length);
  };

  const pick = (index: number) => {
    if (slash !== null) {
      const item = commandItems[index];
      if (item?.type === 'command') {
        pickCommand(item.command);
      } else if (item !== undefined) {
        // Arguments are optional: Enter on `/<skill> ` calls it without them.
        const next = `/${item.skill.name} `;
        edit(next, next.length);
      }
      return;
    }
    const entry = fileItems[index];
    if (mention !== null && entry !== undefined) {
      const result = completeMention(text, mention, entry);
      edit(result.text, result.caret);
    }
  };

  const onKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.nativeEvent.isComposing) {
      return;
    }
    if (menuOpen) {
      if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
        event.preventDefault();
        const step = event.key === 'ArrowDown' ? 1 : -1;
        setHighlight({
          key: menuKey,
          index: (active + step + suggestions.length) % suggestions.length,
        });
        return;
      }
      // A command typed in full runs on Enter, like in the REPL; Tab still completes it.
      const typedInFull =
        event.key === 'Enter' &&
        slash !== null &&
        commandItems.some((item) =>
          item.type === 'command'
            ? item.command.name === slash && !item.command.argumentRequired
            : `/${item.skill.name}` === slash,
        );
      if (!typedInFull && (event.key === 'Tab' || (event.key === 'Enter' && !event.shiftKey))) {
        event.preventDefault();
        pick(active);
        return;
      }
      if (event.key === 'Escape') {
        // Closes the menu only; the next Esc stops the turn.
        event.preventDefault();
        event.stopPropagation();
        setDismissedAt(text);
        return;
      }
    }
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      submit();
    }
  };

  const onChange = (event: ChangeEvent<HTMLTextAreaElement>) => {
    setText(event.target.value);
    setCaret(event.target.selectionStart);
  };

  const attach = async () => {
    if (session === null || inChat) {
      return;
    }
    const picked = await window.harness.dialog.pickFiles(session.cwd);
    if (picked === null) {
      field.current?.focus();
      return;
    }
    const position = field.current?.selectionStart ?? text.length;
    const result = insertMentions(text, position, picked.files);
    edit(result.text, result.caret);
    if (picked.skipped.length > 0) {
      chat.getState().notify({
        tone: 'error',
        text: `Не приложено файлов: ${String(picked.skipped.length)} — вне проекта или с пробелом либо @ в пути`,
      });
    }
  };

  const placeholder = !ready
    ? 'Нет активной сессии'
    : inChat
      ? 'Сообщение… / — команды'
      : session.mode === 'chat'
        ? 'Сообщение… / — команды, @ — файлы'
        : 'Задача для агента… / — команды, @ — файлы';
  const unasked = session === null ? undefined : UNASKED[session.mode];

  return (
    <div className="mx-auto w-full max-w-3xl flex-none px-6 pb-5">
      <ApprovalCard />
      {session !== null && unasked !== undefined && (
        <div
          role="note"
          className="mb-2 flex items-center gap-2 rounded-[10px] border border-accent/30 bg-accent/10 px-3 py-1.5 text-xs text-[#f0c995]"
        >
          <ShieldExclamationPoint size={14} aria-hidden="true" className="flex-none" />
          <span className="min-w-0">
            Режим {session.mode}: модель без вопросов {unasked} в{' '}
            <span className="font-mono break-all">{session.cwd}</span>
          </span>
        </div>
      )}

      <div className="relative rounded-2xl border border-border-strong bg-raised px-2 pt-2 pb-1.5 focus-within:border-[#4a4a4a]">
        {menuOpen && (
          <SuggestionMenu
            id={menuId}
            label={slash !== null ? 'Команды и skills' : 'Файлы проекта'}
            items={suggestions}
            active={active}
            onHover={(index) => setHighlight({ key: menuKey, index })}
            onPick={pick}
          />
        )}
        <textarea
          ref={field}
          aria-label="Сообщение"
          role="combobox"
          aria-expanded={menuOpen}
          aria-controls={menuOpen ? menuId : undefined}
          aria-autocomplete="list"
          aria-activedescendant={menuOpen ? `${menuId}-${String(active)}` : undefined}
          placeholder={placeholder}
          disabled={!ready}
          value={text}
          rows={1}
          onChange={onChange}
          onSelect={(event) => setCaret(event.currentTarget.selectionStart)}
          onKeyDown={onKeyDown}
          className="thin-scroll field-sizing-content block max-h-60 min-h-8 w-full resize-none bg-transparent px-1.5 py-1.5 leading-relaxed text-fg outline-none placeholder:text-muted"
        />
        <Toolbar
          ready={ready}
          inChat={inChat}
          locked={!idle}
          running={running}
          canSubmit={canSubmit}
          onAttach={() => void attach()}
          onSubmit={submit}
        />
      </div>
    </div>
  );
}

interface ToolbarProps {
  ready: boolean;
  /** The session is a chat: files cannot be attached and the mode stays `chat`. */
  inChat: boolean;
  /** A turn or a session change is in flight: settings cannot change now. */
  locked: boolean;
  running: boolean;
  canSubmit: boolean;
  onAttach: () => void;
  onSubmit: () => void;
}

/** What the model does without asking in the modes that deserve a warning. */
const UNASKED: Partial<Record<Mode, string>> = {
  'accept-edits': 'меняет файлы',
  auto: 'меняет файлы и запускает команды',
};

const AGENT_MODES: readonly SelectorOption<Mode>[] = [
  { value: 'plan', label: 'plan', detail: 'только читает и составляет план' },
  { value: 'manual', label: 'manual', detail: 'спрашивает перед каждым изменением' },
  { value: 'accept-edits', label: 'accept-edits', detail: 'правит файлы проекта без вопросов' },
  { value: 'auto', label: 'auto', detail: 'спрашивает только об опасном' },
];
/** A project has the `chat` mode only with a model that cannot call tools. */
const CHAT_ONLY: readonly SelectorOption<Mode>[] = [
  { value: 'chat', label: 'chat', detail: 'модель без инструментов' },
];

function Toolbar({ ready, inChat, locked, running, canSubmit, onAttach, onSubmit }: ToolbarProps) {
  const session = useWorkspace((state) => state.session);
  const providers = useWorkspace((state) => state.providers);
  const models = useWorkspace((state) => state.models);
  const contextUsage = useWorkspace((state) => state.contextUsage);
  const actions = workspace.getState();

  const providerOptions: SelectorOption<Provider>[] = providers.map((item) => ({
    value: item.provider,
    label: item.displayName,
    detail: item.available ? `по умолчанию ${shortModelName(item.defaultModel)}` : 'недоступен',
    title: `${item.provider} · ${item.defaultModel}`,
    disabled: !item.available,
  }));
  const modelOptions: SelectorOption<string>[] = models.map((model) => ({
    value: model.name,
    label: shortModelName(model.name),
    title: model.name,
    detail: [
      model.parameterSize,
      model.quantization,
      model.toolsSupported ? 'tools' : '',
      model.thinkingSupported ? 'thinking' : '',
    ]
      .filter((trait) => trait !== '')
      .join(' · '),
  }));
  const thinkingOn = session?.thinkingEnabled === true;
  const thinkingTitle =
    session?.thinkingSupported === true
      ? `Размышления: ${thinkingOn ? 'вкл' : 'выкл'}`
      : 'Модель не поддерживает размышления';

  return (
    <div className="mt-1 flex items-center gap-0.5">
      <button
        type="button"
        aria-label="Приложить файлы проекта"
        title={inChat ? 'Файлы прикладываются в сессиях проектов' : 'Приложить файлы (@)'}
        disabled={!ready || inChat}
        onClick={onAttach}
        className="grid size-7 place-items-center rounded-lg text-subtle hover:bg-hover hover:text-fg disabled:opacity-50"
      >
        <Plus size={16} aria-hidden="true" />
      </button>
      {session !== null && (
        <>
          {!inChat && (
            <Selector
              label="Режим"
              display={session.mode}
              value={session.mode}
              options={session.toolsSupported ? AGENT_MODES : CHAT_ONLY}
              disabled={locked}
              onSelect={(mode) => void actions.setMode(mode)}
            />
          )}
          <button
            type="button"
            aria-label="Размышления"
            aria-pressed={thinkingOn}
            title={thinkingTitle}
            disabled={locked || !session.thinkingSupported}
            onClick={() => void actions.setThinking(!thinkingOn)}
            className={`flex h-7 items-center gap-1.5 rounded-lg px-2 text-xs hover:bg-hover disabled:opacity-50 disabled:hover:bg-transparent ${
              thinkingOn ? 'text-accent' : 'text-subtle hover:text-fg'
            }`}
          >
            <Brain size={14} aria-hidden="true" />
            thinking
          </button>
        </>
      )}

      <span className="flex-1" />

      {session !== null && (
        <>
          <Selector
            label="Провайдер"
            align="end"
            display={session.provider}
            value={session.provider}
            options={providerOptions}
            disabled={locked}
            onOpen={() => void actions.refreshProviders()}
            onSelect={(provider) => actions.requestProviderSwitch(provider)}
          />
          <Selector
            label="Модель"
            align="end"
            display={<span className="font-mono">{shortModelName(session.model)}</span>}
            tooltip={`Модель: ${session.model}`}
            value={session.model}
            options={modelOptions}
            emptyText="Загрузка моделей…"
            disabled={locked}
            onOpen={() => void actions.refreshModels()}
            onSelect={(model) => void actions.switchModel(model)}
          />
          <ContextRing usage={contextUsage} />
        </>
      )}

      {running ? (
        <button
          type="button"
          aria-label="Остановить ход"
          title="Остановить (Esc)"
          onClick={() => void chat.getState().cancel()}
          className="ml-1 grid size-8 flex-none place-items-center rounded-[9px] bg-fg text-surface hover:bg-white"
        >
          <Square size={12} aria-hidden="true" fill="currentColor" />
        </button>
      ) : (
        <button
          type="button"
          aria-label="Отправить"
          title="Отправить (Enter)"
          disabled={!canSubmit}
          onClick={onSubmit}
          className="ml-1 grid size-8 flex-none place-items-center rounded-[9px] bg-accent text-surface hover:bg-[#ebb574] disabled:bg-[#3a3a3a] disabled:text-muted"
        >
          <ArrowUp size={16} aria-hidden="true" />
        </button>
      )}
    </div>
  );
}
