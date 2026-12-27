import { useEffect, useId, useState, type ReactNode } from 'react';
import type { AgentDefinition, AgentScope } from '@shared/protocol';
import {
  AGENT_MEMORY,
  AGENT_MODES,
  agentNameError,
  fieldProblems,
  hasClaudeModels,
  otherProblems,
  updateAgent,
} from '../../lib/agents';
import { normalizeName } from '../../lib/workflowEditor';
import { agents, providers, useAgents, useWorkspace } from '../../store';
import { renamedAgent, unsavedAgent, type AgentEditor } from '../../store/agents';
import { BackButton } from '../BackButton';
import { ProviderModelFields } from '../ProviderModelFields';
import { SelectBox } from '../SelectBox';
import { Switch, SwitchRow } from '../Switch';

const button =
  'h-8 flex-none rounded-lg border border-border-strong bg-raised px-3 hover:bg-active disabled:opacity-40';
const mainButton =
  'h-8 flex-none rounded-lg bg-accent px-3 font-semibold text-surface hover:bg-accent-hover disabled:opacity-40';
const input =
  'rounded-lg border border-border-strong bg-sidebar px-2.5 py-1.5 text-[13px] text-fg aria-invalid:border-danger';

interface ControlProps {
  id: string;
  'aria-invalid': boolean;
  'aria-describedby': string | undefined;
}

/** A label, its control and the problems of the field under it. */
function Field({
  label,
  problems = [],
  hint,
  children,
}: {
  label: string;
  problems?: string[];
  hint?: string | undefined;
  children: (props: ControlProps) => ReactNode;
}) {
  const id = useId();
  const invalid = problems.length > 0;
  const note = invalid ? problems.join('; ') : hint;
  return (
    <div className="flex flex-col gap-1 text-xs text-muted">
      <label htmlFor={id}>{label}</label>
      {children({
        id,
        'aria-invalid': invalid,
        'aria-describedby': note === undefined ? undefined : `${id}-note`,
      })}
      {note !== undefined && (
        <span id={`${id}-note`} className={invalid ? 'text-danger' : ''}>
          {note}
        </span>
      )}
    </div>
  );
}

/** Values of a field with an own option for a value of the file the harness does not know. */
function ValueSelect<T extends string>({
  value,
  unknown,
  empty,
  options,
  onChange,
  ...props
}: ControlProps & {
  value: T | undefined;
  unknown: unknown;
  empty: string;
  options: Record<T, string>;
  onChange: (value: T | undefined) => void;
}) {
  const broken = value === undefined && unknown !== undefined;
  return (
    <SelectBox
      {...props}
      value={broken ? 'unknown' : (value ?? '')}
      onChange={(event) =>
        onChange(event.target.value === '' ? undefined : (event.target.value as T))
      }
      className="h-8 text-[13px]"
    >
      {broken && (
        <option value="unknown" disabled>
          {typeof unknown === 'string' ? unknown : JSON.stringify(unknown)} (не поддерживается)
        </option>
      )}
      <option value="">{empty}</option>
      {(Object.entries(options) as [T, string][]).map(([key, text]) => (
        <option key={key} value={key}>
          {text}
        </option>
      ))}
    </SelectBox>
  );
}

/** The form of an agent; problems of the harness are shown under their fields. */
export function AgentForm({ editor }: { editor: AgentEditor }) {
  const busy = useAgents((state) => state.busy);
  const kind = useWorkspace(
    (state) => state.providers.find((item) => item.provider === editor.saved.provider)?.kind,
  );
  const [compatible, setCompatible] = useState(true);
  const actions = agents.getState();
  const { definition, problems, skills } = editor;
  const isNew = editor.revision === null;
  const dirty = unsavedAgent(editor);
  const nameError = agentNameError(definition.name);
  const others = otherProblems(problems);
  const foreign = !hasClaudeModels(kind);

  useEffect(() => {
    void providers.getState().refresh();
  }, []);

  const edit = (change: Parameters<typeof updateAgent>[1]): void =>
    actions.changeAgent(updateAgent(definition, change));
  // A skill of the file that the folder does not see stays visible, so it can be unticked.
  const skillNames = [...new Set([...skills.map((skill) => skill.name), ...definition.skills])];
  const skillProblems = fieldProblems(problems, 'skills');

  return (
    <div
      className="flex min-h-0 flex-1 flex-col"
      onKeyDown={(event) => {
        if ((event.metaKey || event.ctrlKey) && event.code === 'KeyS') {
          event.preventDefault();
          if (nameError === null && !busy) {
            void actions.saveAgent();
          }
        }
      }}
    >
      <header className="app-drag flex h-12 flex-none items-center gap-2.5 border-b border-border px-4">
        <BackButton onClick={() => actions.closeEditor()} />
        <h1 className="min-w-0 truncate font-semibold">
          {isNew ? 'Новый агент' : editor.saved.name}
        </h1>
        <span className="flex-none rounded-md bg-active px-2 py-0.5 text-xs text-subtle max-[1100px]:hidden">
          {editor.scope === 'project' ? 'проект' : 'глобальный'}
        </span>
        <span role="status" className="flex-none text-xs text-muted">
          {isNew || dirty ? 'не сохранено' : 'сохранено'}
        </span>
        <span className="flex-1" />
        {!isNew && (
          <>
            {foreign && (
              <label
                title="Claude Code не знает модель агента: в файл пойдёт model: inherit, а сама модель — в поле harness-model"
                className="flex flex-none items-center gap-1.5 text-xs text-muted"
              >
                Для Claude Code
                <Switch label="Для Claude Code" checked={compatible} onChange={setCompatible} />
              </label>
            )}
            <button
              type="button"
              disabled={busy || dirty}
              title={dirty ? 'Сначала сохраните агента' : undefined}
              onClick={() => void actions.exportAgent(foreign && compatible)}
              className={button}
            >
              Выгрузить .md
            </button>
          </>
        )}
        <button
          type="button"
          disabled={busy || nameError !== null}
          onClick={() => void actions.saveAgent()}
          title={nameError ?? 'Сохранить, можно и черновик с проблемами (⌘S)'}
          className={mainButton}
        >
          Сохранить
        </button>
      </header>
      <form
        aria-label="Агент"
        onSubmit={(event) => event.preventDefault()}
        className="thin-scroll min-h-0 flex-1 overflow-y-auto px-5 py-4"
      >
        <div className="mx-auto flex max-w-3xl flex-col gap-3.5">
          {others.length > 0 && (
            <ul
              aria-label="Проблемы"
              className="rounded-lg border border-border bg-raised px-3 py-2 text-[13px] text-danger"
            >
              {others.map((text) => (
                <li key={text}>{text}</li>
              ))}
            </ul>
          )}
          <Field
            label="Имя"
            problems={nameError === null ? [] : [nameError]}
            hint={renamedAgent(editor) ? renameHint(editor) : undefined}
          >
            {(props) => (
              <input
                {...props}
                autoFocus={isNew}
                value={definition.name}
                onChange={(event) => edit({ name: normalizeName(event.target.value) })}
                className={`${input} font-mono`}
              />
            )}
          </Field>
          {isNew && <ScopeField editor={editor} />}
          <Field
            label="Описание"
            problems={fieldProblems(problems, 'description')}
            hint="По описанию модель решает, кому поручить задачу"
          >
            {(props) => (
              <textarea
                {...props}
                rows={2}
                value={definition.description}
                onChange={(event) => edit({ description: event.target.value })}
                className={`${input} resize-y`}
              />
            )}
          </Field>
          <ProviderModelFields
            provider={definition.provider}
            model={definition.model}
            onProvider={(provider) => edit({ provider })}
            onModel={(model) => edit({ model })}
            providerProblems={fieldProblems(problems, 'provider')}
            modelProblems={fieldProblems(problems, 'model')}
          />
          <SwitchRow
            label="Размышления"
            checked={definition.thinking}
            onChange={(thinking) => edit({ thinking })}
          />
          <fieldset className="flex flex-col gap-1">
            <legend className="mb-1 text-xs text-muted">
              Навыки, текст которых агент получает сразу
            </legend>
            {skillNames.length === 0 && <p className="text-xs text-muted">Навыков нет</p>}
            <div className="flex flex-wrap gap-1.5">
              {skillNames.map((name) => (
                <label
                  key={name}
                  title={skills.find((skill) => skill.name === name)?.description}
                  className="flex items-center gap-1.5 rounded-md border border-border-strong px-2 py-1 font-mono text-xs text-subtle"
                >
                  <input
                    type="checkbox"
                    className="accent-accent"
                    checked={definition.skills.includes(name)}
                    onChange={(event) =>
                      edit({
                        skills: event.target.checked
                          ? [...definition.skills, name]
                          : definition.skills.filter((item) => item !== name),
                      })
                    }
                  />
                  {name}
                </label>
              ))}
            </div>
            {skillProblems.length > 0 && (
              <p className="text-xs text-danger">{skillProblems.join('; ')}</p>
            )}
          </fieldset>
          <Field label="Режим разрешений" problems={fieldProblems(problems, 'permissionMode')}>
            {(props) => (
              <ValueSelect<NonNullable<AgentDefinition['permissionMode']>>
                {...props}
                value={definition.permissionMode}
                unknown={definition.extra['permissionMode']}
                empty="Как у вызвавшего"
                options={AGENT_MODES}
                onChange={(permissionMode) => edit({ permissionMode })}
              />
            )}
          </Field>
          <Field label="Память" problems={fieldProblems(problems, 'memory')}>
            {(props) => (
              <ValueSelect<NonNullable<AgentDefinition['memory']>>
                {...props}
                value={definition.memory}
                unknown={definition.extra['memory']}
                empty="нет"
                options={AGENT_MEMORY}
                onChange={(memory) => edit({ memory })}
              />
            )}
          </Field>
          <Field label="Роль" hint="Системный промпт агента: кто он, что делает и чего не делает">
            {(props) => (
              <textarea
                {...props}
                rows={14}
                value={definition.systemPrompt}
                onChange={(event) => edit({ systemPrompt: event.target.value })}
                className={`${input} min-h-40 resize-y font-mono text-xs leading-normal`}
              />
            )}
          </Field>
        </div>
      </form>
    </div>
  );
}

/** What a new name does to the file and to those who use the old one. */
function renameHint({ saved, workflows }: AgentEditor): string {
  const file = `При сохранении файл ${saved.name} переименуется`;
  return workflows.length === 0
    ? file
    : `${file}; старое имя останется в сценариях: ${workflows.join(', ')}`;
}

/** Where a new agent is saved; a stored one stays where it is. */
function ScopeField({ editor }: { editor: AgentEditor }) {
  const inProject = useWorkspace((state) => editor.cwd !== state.chatsDirectory);
  return (
    <Field label="Где хранить">
      {(props) => (
        <SelectBox
          {...props}
          value={editor.scope}
          onChange={(event) => agents.getState().setScope(event.target.value as AgentScope)}
          className="h-8 text-[13px]"
        >
          {inProject && <option value="project">в проекте</option>}
          <option value="global">глобально</option>
        </SelectBox>
      )}
    </Field>
  );
}
