import { ExternalLink, Lock, Pencil, Plus, Search, Trash2 } from 'lucide-react';
import { useEffect, useId, useState, type ReactNode } from 'react';
import type { ClaudeLookup } from '@shared/api';
import type {
  ProviderDefinition,
  ProviderOption,
  ProviderPreset,
  ProviderSummary,
} from '@shared/protocol';
import {
  baseUrlHost,
  choiceLabel,
  editProviderForm,
  keyNeeded,
  kindLabel,
  newProviderForm,
  optionLabel,
  optionValue,
  signsInWithSubscription,
  toProviderDraft,
  type ProviderForm,
} from '../../lib/providers';
import { shortModelName } from '../../lib/models';
import { SelectBox } from '../SelectBox';
import { SETTINGS_PAGE, SettingsHeader } from './SettingsHeader';
import { providers as providersStore, useProviders, useWorkspace } from '../../store';

type View =
  | { name: 'list' }
  | { name: 'presets' }
  | { name: 'form'; form: ProviderForm; preset: ProviderPreset | null; hint: string };

const INPUT =
  'min-w-0 rounded-lg border border-border-strong bg-sidebar px-2.5 py-2 text-fg outline-none focus:border-muted disabled:text-subtle';

/**
 * «Провайдеры» of the settings: the configured providers with their state, a preset picker, and
 * the form that tries and saves a configuration. Providers of the environment are read-only.
 */
export function ProvidersSettings() {
  const [view, setView] = useState<View>({ name: 'list' });
  const loaded = useProviders((state) => state.loaded);

  useEffect(() => {
    void providersStore.getState().refresh();
  }, []);

  if (!loaded) {
    return (
      <>
        <SettingsHeader title="Провайдеры" />
        <p className="px-6 text-[13px] text-muted">Загрузка провайдеров…</p>
      </>
    );
  }
  if (view.name === 'presets') {
    return (
      <PresetPicker
        onBack={() => setView({ name: 'list' })}
        onPick={(preset) => {
          const taken = providersStore.getState().definitions.map((item) => item.provider);
          setView({ name: 'form', form: newProviderForm(preset, taken), preset, hint: '' });
        }}
      />
    );
  }
  if (view.name === 'form') {
    return (
      <ProviderFormView
        initial={view.form}
        preset={view.preset}
        keyHint={view.hint}
        onDone={() => setView({ name: 'list' })}
      />
    );
  }
  return (
    <ProviderList
      onAdd={() => setView({ name: 'presets' })}
      onEdit={(definition) => {
        const preset =
          providersStore.getState().presets.find((item) => item.id === definition.preset) ?? null;
        setView({
          name: 'form',
          form: editProviderForm(definition),
          preset,
          hint: definition.hasKey ? definition.keyHint : '',
        });
      }}
    />
  );
}

function ProviderList({
  onAdd,
  onEdit,
}: {
  onAdd: () => void;
  onEdit: (definition: ProviderDefinition) => void;
}) {
  const definitions = useProviders((state) => state.definitions);
  const error = useProviders((state) => state.error);
  const busy = useProviders((state) => state.busy);
  const summaries = useWorkspace((state) => state.providers);

  return (
    <>
      <SettingsHeader title="Провайдеры" />
      <div className={`${SETTINGS_PAGE} flex flex-col gap-3`}>
        {error !== null && (
          <p
            role="alert"
            className="flex items-start justify-between gap-2 text-[13px] text-danger"
          >
            {error}
            <button
              type="button"
              onClick={() => providersStore.getState().dismissError()}
              className="text-muted hover:text-fg"
            >
              Скрыть
            </button>
          </p>
        )}
        <ul aria-label="Провайдеры" className="flex flex-col gap-1.5">
          {definitions.map((definition) => (
            <ProviderRow
              key={definition.provider}
              definition={definition}
              summary={summaries.find((item) => item.provider === definition.provider)}
              busy={busy}
              onEdit={() => onEdit(definition)}
            />
          ))}
        </ul>
        <div className="flex justify-end">
          <button
            type="button"
            onClick={onAdd}
            className="flex h-8 flex-none items-center gap-1.5 rounded-lg bg-accent px-3 text-[13px] font-semibold text-surface hover:bg-accent-hover"
          >
            <Plus size={14} aria-hidden="true" />
            Добавить
          </button>
        </div>
      </div>
    </>
  );
}

function ProviderRow({
  definition,
  summary,
  busy,
  onEdit,
}: {
  definition: ProviderDefinition;
  summary: ProviderSummary | undefined;
  busy: boolean;
  onEdit: () => void;
}) {
  const stored = definition.source === 'stored';
  const available = summary?.available ?? false;
  const details = [
    kindLabel(definition.kind),
    shortModelName(definition.defaultModel),
    stored ? 'сохранён' : 'из окружения',
    definition.hasKey ? `ключ ••••${definition.keyHint}` : 'без ключа',
  ];
  return (
    <li
      aria-label={definition.displayName}
      className="flex items-center gap-2.5 rounded-lg border border-border px-3 py-2"
    >
      <span
        className={`size-2 flex-none rounded-full ${available ? 'bg-ok' : 'bg-danger'}`}
        title={available ? 'доступен' : 'недоступен'}
        aria-hidden="true"
      />
      <div className="flex min-w-0 flex-1 flex-col leading-tight">
        <span className="truncate text-[13px]">
          {definition.displayName}{' '}
          <span className="font-mono text-xs text-muted">{definition.provider}</span>
          {summary?.active === true && (
            <span className="ml-1.5 text-xs text-accent">● в сессии</span>
          )}
        </span>
        <span className="truncate text-xs text-muted" title={definition.defaultModel}>
          {details.join(' · ')} · {available ? 'доступен' : 'недоступен'}
        </span>
      </div>
      {stored ? (
        <>
          <IconButton label={`Изменить ${definition.provider}`} disabled={busy} onClick={onEdit}>
            <Pencil size={14} aria-hidden="true" />
          </IconButton>
          <IconButton
            label={`Удалить ${definition.provider}`}
            disabled={busy}
            onClick={() => providersStore.getState().requestDelete(definition.provider)}
          >
            <Trash2 size={14} aria-hidden="true" />
          </IconButton>
        </>
      ) : (
        <span
          className="flex items-center gap-1 text-xs text-muted"
          title="Задан переменными окружения: меняется там же, после изменения перезапустите приложение"
        >
          <Lock size={12} aria-hidden="true" />
          только чтение
        </span>
      )}
    </li>
  );
}

function PresetPicker({
  onBack,
  onPick,
}: {
  onBack: () => void;
  onPick: (preset: ProviderPreset) => void;
}) {
  const presets = useProviders((state) => state.presets);
  return (
    <>
      <SettingsHeader title="Новый провайдер" onBack={onBack} />
      <div className={`${SETTINGS_PAGE} flex flex-col gap-3`}>
        <p className="text-[13px] text-subtle">Выберите шаблон: он заполнит адрес и модели.</p>
        <ul aria-label="Шаблоны" className="grid grid-cols-2 gap-2">
          {presets.map((preset) => (
            <li key={preset.id}>
              <button
                type="button"
                onClick={() => onPick(preset)}
                className="flex w-full flex-col gap-1 rounded-lg border border-border-strong bg-surface px-3.5 py-2.5 text-left hover:bg-active"
              >
                <span className="flex items-baseline gap-2">
                  <span className="min-w-0 flex-1 truncate font-semibold">
                    {preset.displayName}
                  </span>
                  {preset.baseUrl !== null && (
                    <span className="flex-none text-xs text-muted">
                      {preset.keyRequired ? 'Нужен ключ' : 'Ключ не обязателен'}
                    </span>
                  )}
                </span>
                <span className="truncate text-xs text-subtle" title={preset.baseUrl ?? undefined}>
                  {preset.baseUrl === null
                    ? 'Свой адрес, ключ не обязателен'
                    : baseUrlHost(preset.baseUrl)}
                </span>
              </button>
            </li>
          ))}
        </ul>
      </div>
    </>
  );
}

function ProviderFormView({
  initial,
  preset,
  keyHint,
  onDone,
}: {
  initial: ProviderForm;
  preset: ProviderPreset | null;
  keyHint: string;
  onDone: () => void;
}) {
  const [form, setForm] = useState(initial);
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null);
  const busy = useProviders((state) => state.busy);
  const ids = {
    provider: useId(),
    name: useId(),
    key: useId(),
    url: useId(),
    model: useId(),
    models: useId(),
    headers: useId(),
    context: useId(),
  };
  const creating = form.mode === 'create';
  const change = (patch: Partial<ProviderForm>) => {
    setForm((current) => ({ ...current, ...patch }));
    setMessage(null);
  };

  const draft = () => {
    const parsed = toProviderDraft(form);
    if (!parsed.ok) {
      setMessage({ ok: false, text: parsed.error });
      return null;
    }
    return parsed.value;
  };

  const test = async () => {
    const value = draft();
    if (value === null) {
      return;
    }
    setMessage({ ok: true, text: 'Проверка…' });
    const outcome = await providersStore.getState().test(value);
    setMessage(
      outcome.ok
        ? {
            ok: true,
            text: `Подключение работает: моделей ${String(outcome.value.models.length)}, ответ «${outcome.value.reply.trim().slice(0, 80)}»`,
          }
        : { ok: false, text: outcome.error },
    );
  };

  const save = async () => {
    const value = draft();
    if (value === null) {
      return;
    }
    const outcome = await providersStore.getState().save(form.mode, value);
    if (outcome.ok) {
      onDone();
    } else {
      setMessage({ ok: false, text: outcome.error });
    }
  };

  const keyPlaceholder =
    keyHint !== ''
      ? `сохранён ••••${keyHint}; пусто — оставить`
      : signsInWithSubscription(form, preset)
        ? 'не нужен для входа по подписке'
        : keyNeeded(form, preset)
          ? 'обязателен'
          : 'не обязателен';

  return (
    <>
      <SettingsHeader
        title={creating ? 'Новый провайдер' : form.displayName || form.provider}
        onBack={onDone}
      />
      <form
        aria-label={creating ? 'Новый провайдер' : `Провайдер ${form.provider}`}
        className={`${SETTINGS_PAGE} flex flex-col gap-3`}
        onSubmit={(event) => {
          event.preventDefault();
          void save();
        }}
      >
        <p className="text-[13px] text-subtle">
          По шаблону <span className="text-fg">{preset?.displayName ?? form.preset}</span>
          {preset !== null &&
            kindLabel(preset.kind) !== preset.displayName &&
            ` (${kindLabel(preset.kind)})`}
          . Пустые поля берутся из шаблона.
        </p>

        <Field id={ids.provider} label="Идентификатор">
          <input
            id={ids.provider}
            value={form.provider}
            disabled={!creating}
            spellCheck={false}
            onChange={(event) => change({ provider: event.target.value })}
            className={`${INPUT} font-mono text-[13px]`}
          />
        </Field>
        <Field id={ids.name} label="Название">
          <input
            id={ids.name}
            value={form.displayName}
            placeholder={preset?.displayName ?? ''}
            onChange={(event) => change({ displayName: event.target.value })}
            className={INPUT}
          />
        </Field>
        <Field
          id={ids.key}
          label="API-ключ"
          hint={
            preset?.keysPage != null && (
              <a
                href={preset.keysPage}
                target="_blank"
                rel="noreferrer"
                className="flex items-center gap-1 text-accent hover:underline"
              >
                Получить ключ
                <ExternalLink size={11} aria-hidden="true" />
              </a>
            )
          }
        >
          <input
            id={ids.key}
            type="password"
            autoComplete="off"
            spellCheck={false}
            value={form.apiKey}
            placeholder={keyPlaceholder}
            onChange={(event) => change({ apiKey: event.target.value })}
            className={`${INPUT} font-mono text-[13px]`}
          />
        </Field>
        <Field id={ids.url} label="Адрес API">
          <input
            id={ids.url}
            value={form.baseUrl}
            spellCheck={false}
            placeholder={preset?.baseUrl ?? 'https://…/v1'}
            onChange={(event) => change({ baseUrl: event.target.value })}
            className={`${INPUT} font-mono text-[13px]`}
          />
        </Field>
        <Field id={ids.model} label="Модель по умолчанию">
          <input
            id={ids.model}
            value={form.defaultModel}
            spellCheck={false}
            placeholder={preset?.defaultModel ?? ''}
            onChange={(event) => change({ defaultModel: event.target.value })}
            className={`${INPUT} font-mono text-[13px]`}
          />
        </Field>

        {preset !== null && preset.options.length > 0 && (
          <OptionFields
            preset={preset}
            form={form}
            onChange={(name, value) => change({ options: { ...form.options, [name]: value } })}
          />
        )}

        <details className="rounded-lg border border-border px-3 py-2">
          <summary className="cursor-pointer text-[13px] text-subtle">Расширенные</summary>
          <div className="mt-2.5 flex flex-col gap-3">
            <Field
              id={ids.models}
              label="Модели"
              hint="По строке: имя [контекст] [reasoning]. Пусто — модели шаблона или /models."
            >
              <textarea
                id={ids.models}
                rows={3}
                spellCheck={false}
                value={form.models}
                onChange={(event) => change({ models: event.target.value })}
                className={`${INPUT} font-mono text-[13px]`}
              />
            </Field>
            <Field id={ids.headers} label="Заголовки" hint="По строке: Имя: значение">
              <textarea
                id={ids.headers}
                rows={2}
                spellCheck={false}
                value={form.headers}
                onChange={(event) => change({ headers: event.target.value })}
                className={`${INPUT} font-mono text-[13px]`}
              />
            </Field>
            <Field
              id={ids.context}
              label="Контекст по умолчанию"
              hint="Токены для моделей, чей контекст неизвестен"
            >
              <input
                id={ids.context}
                inputMode="numeric"
                value={form.fallbackContextLength}
                onChange={(event) => change({ fallbackContextLength: event.target.value })}
                className={INPUT}
              />
            </Field>
          </div>
        </details>

        {message !== null && (
          <p
            role={message.ok ? 'status' : 'alert'}
            className={`text-[13px] ${message.ok ? 'text-ok' : 'text-danger'}`}
          >
            {message.text}
          </p>
        )}
        <div className="flex justify-end gap-2">
          <button
            type="button"
            disabled={busy}
            onClick={() => void test()}
            className="h-8 rounded-lg border border-border-strong px-3 text-[13px] hover:bg-active disabled:opacity-60"
          >
            Проверить подключение
          </button>
          <button
            type="submit"
            disabled={busy}
            className="h-8 rounded-lg bg-accent px-3 text-[13px] font-semibold text-surface hover:bg-accent-hover disabled:opacity-60"
          >
            Сохранить
          </button>
        </div>
      </form>
    </>
  );
}

/** Settings only providers of the kind have, such as the path and the sign-in of Claude Code. */
function OptionFields({
  preset,
  form,
  onChange,
}: {
  preset: ProviderPreset;
  form: ProviderForm;
  onChange: (name: string, value: string) => void;
}) {
  return (
    <fieldset aria-label={`Настройки ${kindLabel(preset.kind)}`} className="flex flex-col gap-3">
      {preset.options.map((option) =>
        preset.kind === 'claude-code' && option.name === 'executable' ? (
          <ClaudeExecutableField
            key={option.name}
            option={option}
            value={form.options[option.name] ?? ''}
            onChange={(value) => onChange(option.name, value)}
          />
        ) : (
          <OptionField
            key={option.name}
            option={option}
            form={form}
            hint={
              preset.kind === 'claude-code' &&
              option.name === 'auth' &&
              signsInWithSubscription(form, preset)
                ? 'Подписку можно использовать только лично, со своим неизменённым claude: вход — в терминале, claude /login. Если harness пользуются другие люди, выберите вход по API-ключу.'
                : undefined
            }
            onChange={(value) => onChange(option.name, value)}
          />
        ),
      )}
    </fieldset>
  );
}

function OptionField({
  option,
  form,
  hint,
  onChange,
}: {
  option: ProviderOption;
  form: ProviderForm;
  hint: string | undefined;
  onChange: (value: string) => void;
}) {
  const id = useId();
  const own = form.options[option.name] ?? '';
  if (option.type === 'choice') {
    return (
      <Field id={id} label={optionLabel(option)} hint={hint}>
        <SelectBox
          id={id}
          value={optionValue(form, option)}
          onChange={(event) => onChange(event.target.value)}
          className="py-2 text-fg"
        >
          {option.defaultValue === null && <option value="">по умолчанию</option>}
          {option.choices.map((choice) => (
            <option key={choice.value} value={choice.value}>
              {choiceLabel(option, choice.value)}
            </option>
          ))}
        </SelectBox>
      </Field>
    );
  }
  return (
    <Field id={id} label={optionLabel(option)} hint={hint}>
      <input
        id={id}
        value={own}
        spellCheck={false}
        inputMode={option.type === 'positive-integer' ? 'numeric' : undefined}
        placeholder={option.defaultValue ?? 'не задан'}
        onChange={(event) => onChange(event.target.value)}
        className={INPUT}
      />
    </Field>
  );
}

/** Path to `claude`: «Найти» looks it up (or checks the typed path) and shows its version. */
function ClaudeExecutableField({
  option,
  value,
  onChange,
}: {
  option: ProviderOption;
  value: string;
  onChange: (value: string) => void;
}) {
  const id = useId();
  const [lookup, setLookup] = useState<ClaudeLookup | 'pending' | null>(null);

  const locate = async () => {
    setLookup('pending');
    const result = await window.harness.claudeCode.locate({ executable: value });
    setLookup(result);
    if (result.found && value.trim() === '') {
      onChange(result.path);
    }
  };

  return (
    <Field
      id={id}
      label={optionLabel(option)}
      hint="Пусто — claude из PATH или login shell. «Найти» проверяет путь и версию."
    >
      <div className="flex gap-2">
        <input
          id={id}
          value={value}
          spellCheck={false}
          placeholder="из PATH"
          onChange={(event) => {
            onChange(event.target.value);
            setLookup(null);
          }}
          className={`${INPUT} flex-1 font-mono text-[13px]`}
        />
        <button
          type="button"
          disabled={lookup === 'pending'}
          onClick={() => void locate()}
          className="flex h-8 flex-none items-center gap-1.5 rounded-lg border border-border-strong px-3 text-[13px] hover:bg-active disabled:opacity-60"
        >
          <Search size={14} aria-hidden="true" />
          Найти
        </button>
      </div>
      {lookup !== null && (
        <p
          role={lookup !== 'pending' && !lookup.found ? 'alert' : 'status'}
          aria-label="claude"
          className={`text-xs ${lookup !== 'pending' && !lookup.found ? 'text-danger' : 'text-ok'}`}
        >
          {lookup === 'pending'
            ? 'Поиск claude…'
            : lookup.found
              ? `Найден ${lookup.path}: ${lookup.version}`
              : lookup.error}
        </p>
      )}
    </Field>
  );
}

function Field({
  id,
  label,
  hint,
  children,
}: {
  id: string;
  label: string;
  hint?: ReactNode;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-1.5">
      <div className="flex items-center justify-between">
        <label htmlFor={id} className="text-xs text-subtle">
          {label}
        </label>
        {typeof hint !== 'string' && hint}
      </div>
      {children}
      {typeof hint === 'string' && <span className="text-xs text-muted">{hint}</span>}
    </div>
  );
}

function IconButton({
  label,
  disabled,
  onClick,
  children,
}: {
  label: string;
  disabled: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      title={label}
      disabled={disabled}
      onClick={onClick}
      className="grid size-7 flex-none place-items-center rounded-md text-muted hover:bg-active hover:text-fg disabled:opacity-50"
    >
      {children}
    </button>
  );
}
