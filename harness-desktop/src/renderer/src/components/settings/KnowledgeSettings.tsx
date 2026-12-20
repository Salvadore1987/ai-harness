import {
  Download,
  FilePlus,
  FolderPlus,
  Plus,
  RefreshCw,
  Square,
  Trash2,
  Upload,
  X,
} from 'lucide-react';
import { useEffect, useMemo, useRef, useState } from 'react';
import type { KnowledgeCollection } from '@shared/protocol';
import {
  formatSize,
  knowledgeGroups,
  sourceSession,
  type KnowledgeGroup,
} from '../../lib/knowledge';
import { knowledge, useKnowledge, useWorkspace, workspace } from '../../store';
import type { IndexingProgress, KnowledgeExportOptions } from '../../store/knowledge';
import { Switch } from '../Switch';

const actionButton =
  'flex h-7 items-center gap-1.5 rounded-lg border border-border-strong px-2 text-[12px] hover:bg-active disabled:opacity-50';
const iconButton =
  'grid size-7 flex-none place-items-center rounded-md text-muted hover:bg-active hover:text-danger disabled:opacity-50';

/** «База знаний» of the settings: the global switch, the collections by scope, the import. */
export function KnowledgeSettings() {
  const enabled = useWorkspace((state) => state.prefs.knowledgeEnabled);
  const projects = useWorkspace((state) => state.prefs.projects);
  const connected = useWorkspace((state) => state.connected);
  const collections = useKnowledge((state) => state.collections);
  const loaded = useKnowledge((state) => state.loaded);
  const busy = useKnowledge((state) => state.busy);
  const importing = useKnowledge((state) => state.importing);
  const progress = useKnowledge((state) => state.progress);
  const error = useKnowledge((state) => state.error);
  const notice = useKnowledge((state) => state.notice);

  useEffect(() => {
    if (connected) {
      void knowledge.getState().refresh();
    }
  }, [connected]);

  const groups = useMemo(() => knowledgeGroups(collections, projects), [collections, projects]);
  const imported = Object.entries(progress).find(
    ([id]) => !collections.some((item) => item.id === id),
  )?.[1];

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-1">
        <Switch
          label="Искать в базе знаний в новых сессиях"
          checked={enabled}
          onChange={(next) => void workspace.getState().setKnowledgeDefault(next)}
        />
        <span className="text-[12px] text-muted">
          Модель находит в коллекциях фрагменты по смыслу и ссылается на них. В открытой сессии база
          знаний переключается в шапке или на вкладке «Контекст».
        </span>
      </div>

      {(error ?? notice) !== null && (
        <p
          role={error === null ? 'status' : 'alert'}
          className={`flex items-start gap-2 text-[12.5px] ${error === null ? 'text-ok' : 'text-danger'}`}
        >
          <span className="min-w-0 flex-1 break-words">{error ?? notice}</span>
          <button
            type="button"
            aria-label="Скрыть сообщение"
            onClick={() => knowledge.getState().dismiss()}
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
          <GroupView key={group.project ?? ''} group={group} progress={progress} disabled={busy} />
        ))
      )}

      <div className="flex flex-col gap-2 border-t border-border pt-3">
        <div className="flex items-center gap-2">
          <span className="flex-1 text-xs text-subtle">
            Коллекция из архива; коллекция проекта загрузится в открытый проект
          </span>
          <button
            type="button"
            disabled={busy || !loaded}
            onClick={() => void knowledge.getState().importBundle()}
            className={actionButton}
          >
            <Upload size={13} aria-hidden="true" />
            Загрузить…
          </button>
        </div>
        {importing && <Progress label="Загрузка архива" value={imported} />}
      </div>
    </div>
  );
}

function GroupView({
  group,
  progress,
  disabled,
}: {
  group: KnowledgeGroup;
  progress: Readonly<Record<string, IndexingProgress>>;
  disabled: boolean;
}) {
  const [name, setName] = useState('');
  const input = useRef<HTMLInputElement>(null);
  const create = async () => {
    const trimmed = name.trim();
    if (trimmed !== '' && (await knowledge.getState().create(trimmed, group.project))) {
      setName('');
    }
    // The button is disabled while saving: focus goes back to the field.
    input.current?.focus();
  };
  return (
    <section className="flex flex-col gap-1.5" aria-label={`База знаний: ${group.label}`}>
      <h3 className="flex items-baseline gap-2 text-xs text-subtle">
        <span className="font-medium text-fg-soft">{group.label}</span>
        {group.project !== null && (
          <span className="truncate font-mono text-[11px] text-muted" title={group.project}>
            {group.project}
          </span>
        )}
      </h3>
      {group.collections.length === 0 && <p className="text-[12.5px] text-muted">Коллекций нет</p>}
      <ul className="flex flex-col gap-2">
        {group.collections.map((collection) => (
          <CollectionRow
            key={collection.id}
            collection={collection}
            progress={progress[collection.id]}
            disabled={disabled}
          />
        ))}
      </ul>
      <form
        className="flex gap-2"
        onSubmit={(event) => {
          event.preventDefault();
          void create();
        }}
      >
        <input
          ref={input}
          value={name}
          onChange={(event) => setName(event.target.value)}
          placeholder="Новая коллекция, например docs"
          aria-label={`Новая коллекция: ${group.label}`}
          spellCheck={false}
          className="min-w-0 flex-1 rounded-lg border border-border-strong bg-[#1b1b1b] px-2.5 py-1.5 text-[12.5px] text-fg outline-none focus:border-muted"
        />
        <button
          type="submit"
          aria-label={`Создать коллекцию: ${group.label}`}
          disabled={disabled || name.trim() === ''}
          className="grid size-8 flex-none place-items-center rounded-lg border border-border-strong hover:bg-active disabled:opacity-50"
        >
          <Plus size={14} aria-hidden="true" />
        </button>
      </form>
    </section>
  );
}

function CollectionRow({
  collection,
  progress,
  disabled,
}: {
  collection: KnowledgeCollection;
  progress: IndexingProgress | undefined;
  disabled: boolean;
}) {
  const [exporting, setExporting] = useState(false);
  const actions = knowledge.getState();
  const { name, indexing } = collection;
  const locked = disabled || indexing;
  return (
    <li
      aria-label={name}
      className="flex flex-col gap-2 rounded-lg border border-border bg-[#1b1b1b] px-3 py-2.5"
    >
      <div className="flex items-center gap-2">
        <span className="min-w-0 flex-1">
          <span className="block truncate text-[13px] font-medium">{name}</span>
          <span className="block truncate text-[11.5px] text-muted">
            документов: {collection.documents} · {formatSize(collection.sizeBytes)} ·{' '}
            {collection.embeddingModel}
          </span>
        </span>
        <Switch
          label={`Искать в ${name}`}
          showLabel={false}
          checked={collection.enabled}
          disabled={disabled}
          title={collection.enabled ? 'Поиск включён' : 'Поиск выключен'}
          onChange={(next) => void actions.setEnabled(collection, next)}
        />
        <button
          type="button"
          aria-label={`Удалить ${name}`}
          disabled={locked}
          onClick={() => actions.requestDelete(collection)}
          className={iconButton}
        >
          <Trash2 size={13} aria-hidden="true" />
        </button>
      </div>

      <Sources collection={collection} disabled={locked} />

      {indexing ? (
        <div className="flex items-center gap-2">
          <Progress label={`Индексация ${name}`} value={progress} />
          <button
            type="button"
            onClick={() => void actions.cancel(collection)}
            className={actionButton}
          >
            <Square size={12} aria-hidden="true" />
            Остановить
          </button>
        </div>
      ) : (
        <div className="flex flex-wrap gap-1.5">
          <button
            type="button"
            disabled={locked}
            onClick={() => void actions.addSources(collection, 'folder')}
            className={actionButton}
          >
            <FolderPlus size={13} aria-hidden="true" />
            Папка…
          </button>
          <button
            type="button"
            disabled={locked}
            onClick={() => void actions.addSources(collection, 'file')}
            className={actionButton}
          >
            <FilePlus size={13} aria-hidden="true" />
            Файл…
          </button>
          <button
            type="button"
            disabled={locked || collection.sources.length === 0}
            onClick={() => void actions.index(collection)}
            className={actionButton}
          >
            <RefreshCw size={13} aria-hidden="true" />
            Переиндексировать
          </button>
          <button
            type="button"
            disabled={locked || collection.documents === 0}
            aria-expanded={exporting}
            onClick={() => setExporting(!exporting)}
            className={actionButton}
          >
            <Download size={13} aria-hidden="true" />
            Выгрузить…
          </button>
        </div>
      )}
      {exporting && !indexing && (
        <ExportForm
          collection={collection}
          disabled={disabled}
          onDone={() => setExporting(false)}
        />
      )}
    </li>
  );
}

function Sources({ collection, disabled }: { collection: KnowledgeCollection; disabled: boolean }) {
  const sessionsByCwd = useWorkspace((state) => state.sessionsByCwd);
  const titles = useWorkspace((state) => state.prefs.titles);
  if (collection.sources.length === 0) {
    return <p className="text-[12px] text-muted">Источников нет: добавьте папку или файл</p>;
  }
  return (
    <ul aria-label={`Источники ${collection.name}`} className="flex flex-col">
      {collection.sources.map(({ kind, location }) => {
        const label =
          kind === 'session'
            ? (sourceSession(location, sessionsByCwd, titles)?.title ??
              `Сессия ${location.slice(0, 8)}`)
            : kind === 'imported'
              ? `${location} (из архива)`
              : location;
        return (
          <li key={`${kind} ${location}`} className="flex items-center gap-2">
            <span
              title={location}
              className={`min-w-0 flex-1 truncate text-[12px] text-fg-soft ${kind === 'session' ? '' : 'font-mono'}`}
            >
              {label}
            </span>
            <button
              type="button"
              aria-label={`Убрать источник ${label}`}
              disabled={disabled}
              onClick={() => void knowledge.getState().removeSource(collection, location)}
              className={iconButton}
            >
              <X size={13} aria-hidden="true" />
            </button>
          </li>
        );
      })}
    </ul>
  );
}

const FORMATS: readonly {
  format: KnowledgeExportOptions['format'];
  label: string;
  hint: string;
}[] = [
  { format: 'bundle', label: 'Архив', hint: '.zip — можно загрузить обратно' },
  { format: 'jsonl', label: 'JSONL', hint: '.jsonl — для других систем' },
];

function ExportForm({
  collection,
  disabled,
  onDone,
}: {
  collection: KnowledgeCollection;
  disabled: boolean;
  onDone: () => void;
}) {
  const [options, setOptions] = useState<KnowledgeExportOptions>({
    format: 'bundle',
    vectors: true,
  });
  const run = async () => {
    if (await knowledge.getState().exportTo(collection, options)) {
      onDone();
    }
  };
  return (
    <form
      aria-label={`Выгрузка ${collection.name}`}
      className="flex flex-col gap-1.5 border-t border-border pt-2 text-[12.5px]"
      onSubmit={(event) => {
        event.preventDefault();
        void run();
      }}
    >
      {FORMATS.map((item) => (
        <label key={item.format} className="flex cursor-pointer items-baseline gap-2">
          <input
            type="radio"
            name={`knowledge-format-${collection.id}`}
            checked={options.format === item.format}
            onChange={() => setOptions({ ...options, format: item.format })}
            className="accent-accent"
          />
          {item.label}
          <span className="text-[11.5px] text-muted">{item.hint}</span>
        </label>
      ))}
      <label className="flex cursor-pointer items-center gap-2">
        <input
          type="checkbox"
          checked={options.vectors}
          onChange={(event) => setOptions({ ...options, vectors: event.target.checked })}
          className="accent-accent"
        />
        С векторами
      </label>
      <p className="text-[12px] text-accent">
        Файл будет содержать текст документов: не отправляйте его тем, кому их нельзя видеть.
      </p>
      <button type="submit" disabled={disabled} className={`${actionButton} self-start`}>
        Выбрать файл…
      </button>
    </form>
  );
}

function Progress({ label, value }: { label: string; value: IndexingProgress | undefined }) {
  const percent =
    value === undefined || value.total === 0 ? 0 : Math.round((value.done / value.total) * 100);
  return (
    <div className="flex min-w-0 flex-1 items-center gap-2">
      <div
        role="progressbar"
        aria-label={label}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        className="h-1.5 flex-1 overflow-hidden rounded-full bg-border-strong"
      >
        <div className="h-full rounded-full bg-accent" style={{ width: `${String(percent)}%` }} />
      </div>
      <span className="flex-none text-[11.5px] text-muted">
        {value === undefined ? 'подготовка…' : `${String(value.done)} из ${String(value.total)}`}
      </span>
    </div>
  );
}
