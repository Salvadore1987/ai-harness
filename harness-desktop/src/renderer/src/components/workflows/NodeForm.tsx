import { Plus, Trash2, X } from 'lucide-react';
import { useEffect, useId, useState } from 'react';
import type { WorkflowDefinition, WorkflowNode } from '@shared/protocol';
import { changesFiles, toolLabel } from '../../lib/tools';
import {
  addOutcome,
  connect,
  disconnect,
  nodeIdError,
  outcomeError,
  removeNode,
  removeOutcome,
  renameNode,
  renameOutcome,
  targetChoices,
  updateNode,
} from '../../lib/workflowEditor';
import { END } from '../../lib/workflows';
import { useProviders, useWorkflows, useWorkspace, workflows } from '../../store';
import { SelectBox } from '../SelectBox';
import { Switch } from '../Switch';

const field =
  'rounded-lg border border-border-strong bg-[#181818] px-2.5 py-1.5 text-[13px] text-fg';
const label = 'flex flex-col gap-1 text-xs text-muted';
const iconButton =
  'grid size-7 flex-none place-items-center rounded-lg text-muted hover:bg-active hover:text-fg';

const KIND: Record<WorkflowNode['type'], string> = {
  agent: 'Агент',
  decision: 'Решение человека',
  join: 'Ждёт все ветки',
};

/**
 * Text field that applies its value on Enter or when it loses focus, if the value is valid. A new
 * value from outside needs a new `key`.
 */
function CommitField({
  value,
  error,
  onCommit,
  ...props
}: {
  value: string;
  error: (value: string) => string | null;
  onCommit: (value: string) => void;
  'aria-label'?: string;
  className?: string;
}) {
  const [draft, setDraft] = useState(value);
  const errorId = useId();
  const problem = draft === value ? null : error(draft);
  const commit = (): void => {
    if (problem === null && draft !== value) {
      onCommit(draft);
    }
  };
  return (
    <>
      <input
        {...props}
        value={draft}
        aria-invalid={problem !== null}
        aria-describedby={problem === null ? undefined : errorId}
        onChange={(event) => setDraft(event.target.value)}
        onBlur={commit}
        onKeyDown={(event) => {
          if (event.key === 'Enter') {
            commit();
          } else if (event.key === 'Escape') {
            setDraft(value);
          }
        }}
      />
      {problem !== null && (
        <span id={errorId} className="text-xs text-danger">
          {problem}
        </span>
      )}
    </>
  );
}

/** Models offered for a provider: those of its configuration and those it has installed. */
function useModelChoices(provider: string | undefined): string[] {
  const definitions = useProviders((state) => state.definitions);
  const summaries = useWorkspace((state) => state.providers);
  const [listed, setListed] = useState<{ provider: string; names: string[] }>();
  useEffect(() => {
    if (provider === undefined) {
      return;
    }
    let current = true;
    window.harness.model
      .list({ provider })
      .then(({ models }) => {
        if (current) {
          setListed({ provider, names: models.map((model) => model.name) });
        }
      })
      // An unavailable provider offers only the models of its configuration.
      .catch(() => undefined);
    return () => {
      current = false;
    };
  }, [provider]);
  if (provider === undefined) {
    return [];
  }
  const names = [
    summaries.find((item) => item.provider === provider)?.defaultModel ?? '',
    ...(definitions.find((item) => item.provider === provider)?.models.map((model) => model.name) ??
      []),
    ...(listed?.provider === provider ? listed.names : []),
  ];
  return [...new Set(names.filter((name) => name !== ''))];
}

/** Everything of a node, links included, so the graph is built from the keyboard as well. */
export function NodeForm({ definition, id }: { definition: WorkflowDefinition; id: string }) {
  const node = definition.nodes[id];
  const tools = useWorkflows((state) => state.editor?.tools ?? []);
  const providers = useWorkspace((state) => state.providers);
  const models = useModelChoices(node?.provider);
  if (node === undefined) {
    return null;
  }
  const actions = workflows.getState();
  const change = (next: WorkflowDefinition): void => actions.changeWorkflow(next);
  const edit = (fields: Parameters<typeof updateNode>[2]): void =>
    change(updateNode(definition, id, fields));
  const chosen = new Set(node.tools ?? []);
  // A tool of the file that harness does not know stays visible, so it can be unticked.
  const toolNames = [
    ...tools.map((tool) => tool.name),
    ...[...chosen].filter((name) => !tools.some((tool) => tool.name === name)),
  ];

  return (
    <form
      aria-label={`Узел ${id}`}
      className="flex flex-col gap-3"
      onSubmit={(event) => event.preventDefault()}
    >
      <div className="flex items-center gap-2">
        <h2 className="flex flex-1 items-center gap-2 font-semibold">
          {id}
          <span className="rounded-md bg-active px-2 py-0.5 text-xs font-normal text-subtle">
            {KIND[node.type]}
          </span>
          {definition.start === id && (
            <span className="text-xs font-normal text-accent">первый узел</span>
          )}
        </h2>
        <button
          type="button"
          aria-label={`Удалить узел ${id}`}
          title="Удалить узел"
          onClick={() => {
            change(removeNode(definition, id));
            actions.selectNode(null);
          }}
          className={iconButton}
        >
          <Trash2 size={15} aria-hidden="true" />
        </button>
      </div>
      <label className={label}>
        Имя узла
        <CommitField
          value={id}
          error={(value) => nodeIdError(definition, value, id)}
          onCommit={(value) => {
            change(renameNode(definition, id, value));
            actions.selectNode(value);
          }}
          className={field}
        />
      </label>
      {definition.start !== id && (
        <button
          type="button"
          onClick={() => change({ ...definition, start: id })}
          className="self-start text-[13px] text-accent hover:underline"
        >
          Сделать первым узлом
        </button>
      )}

      {node.type === 'agent' && (
        <>
          <div className={label}>
            Провайдер и модель
            <div className="flex gap-2">
              <SelectBox
                aria-label="Провайдер"
                value={node.provider ?? ''}
                onChange={(event) =>
                  edit({ provider: event.target.value === '' ? undefined : event.target.value })
                }
                className="h-8 flex-1 text-[13px]"
              >
                <option value="">не выбран</option>
                {node.provider !== undefined &&
                  !providers.some((item) => item.provider === node.provider) && (
                    <option value={node.provider}>{node.provider} (не настроен)</option>
                  )}
                {providers.map((item) => (
                  <option key={item.provider} value={item.provider}>
                    {item.displayName}
                    {item.available ? '' : ' (недоступен)'}
                  </option>
                ))}
              </SelectBox>
              <SelectBox
                aria-label="Модель"
                value={node.model ?? ''}
                onChange={(event) =>
                  edit({ model: event.target.value === '' ? undefined : event.target.value })
                }
                className="h-8 min-w-0 flex-1 text-[13px]"
              >
                <option value="">не выбрана</option>
                {node.model !== undefined && !models.includes(node.model) && (
                  <option value={node.model}>{node.model} (не найдена)</option>
                )}
                {models.map((name) => (
                  <option key={name} value={name}>
                    {name}
                  </option>
                ))}
              </SelectBox>
            </div>
          </div>
          <Switch
            label="Рассуждения (thinking)"
            checked={node.thinking === true}
            onChange={(checked) => edit({ thinking: checked ? true : undefined })}
          />
        </>
      )}

      {node.type !== 'join' ? (
        <label className={label}>
          {node.type === 'agent' ? 'Промпт' : 'Вопрос'}
          <textarea
            rows={6}
            value={node.prompt ?? ''}
            onChange={(event) => edit({ prompt: event.target.value })}
            className={`${field} min-h-24 resize-y font-mono text-xs leading-normal`}
          />
          <span className="text-xs text-muted">
            {'{{input}}'} — задача, {'{{имя узла}}'} — его последний ответ или комментарий решения
          </span>
        </label>
      ) : (
        <p className="text-[13px] text-muted">Узел ждёт, пока закончат все параллельные ветки.</p>
      )}

      {node.type === 'agent' && (
        <fieldset className="flex flex-col gap-1">
          <legend className="mb-1 text-xs text-muted">
            Инструменты{' '}
            <span className="text-accent">· оранжевые меняют файлы или запускают команды</span>
          </legend>
          {toolNames.length === 0 && <p className="text-xs text-muted">Список пуст</p>}
          <div className="flex flex-wrap gap-1.5">
            {toolNames.map((name) => (
              <label
                key={name}
                title={name}
                className={`flex items-center gap-1.5 rounded-[7px] border border-border-strong px-2 py-1 text-xs ${
                  changesFiles(name) ? 'text-accent' : 'text-subtle'
                }`}
              >
                <input
                  type="checkbox"
                  checked={chosen.has(name)}
                  onChange={(event) => {
                    const next = event.target.checked
                      ? [...chosen, name]
                      : [...chosen].filter((item) => item !== name);
                    edit({ tools: next.length === 0 ? undefined : next });
                  }}
                />
                {toolLabel(name)}
              </label>
            ))}
          </div>
        </fieldset>
      )}

      <Outcomes definition={definition} id={id} node={node} />
      {node.type !== 'join' && (
        <label className={label}>
          Сколько раз узел может выполниться
          <input
            type="number"
            min={1}
            max={20}
            placeholder="3"
            value={node.maxVisits ?? ''}
            onChange={(event) =>
              edit({
                maxVisits: event.target.value === '' ? undefined : Number(event.target.value),
              })
            }
            className={field}
          />
        </label>
      )}
      {node.type !== 'join' && (
        <label className={label}>
          При исчерпании лимита
          <SelectBox
            value={node.onLimit ?? ''}
            onChange={(event) =>
              edit({ onLimit: event.target.value === '' ? undefined : event.target.value })
            }
            className="h-8 text-[13px]"
          >
            <option value="">запуск останавливается с ошибкой</option>
            {Object.entries(definition.nodes)
              .filter(([key, other]) => other.type === 'decision' && key !== id)
              .map(([key]) => (
                <option key={key} value={key}>
                  спросить человека: {key}
                </option>
              ))}
          </SelectBox>
        </label>
      )}
    </form>
  );
}

/** Outcomes of a node with their targets: the keyboard way to link nodes. */
function Outcomes({
  definition,
  id,
  node,
}: {
  definition: WorkflowDefinition;
  id: string;
  node: WorkflowNode;
}) {
  const change = (next: WorkflowDefinition): void => workflows.getState().changeWorkflow(next);
  const fixed = node.type === 'join';
  return (
    <fieldset className="flex flex-col gap-2">
      <legend className="mb-1 text-xs text-muted">Исходы и куда они ведут</legend>
      {Object.entries(node.outcomes ?? {}).map(([outcome, targets]) => (
        <div
          key={outcome}
          className="flex flex-col gap-1.5 border-b border-border pb-2 last:border-b-0"
        >
          <div className="flex items-center gap-1.5">
            {fixed ? (
              <span className="flex-1 font-mono text-sm">{outcome}</span>
            ) : (
              <div className="flex flex-1 flex-col">
                <CommitField
                  aria-label="Исход"
                  value={outcome}
                  error={(value) => outcomeError(node, value, outcome)}
                  onCommit={(value) => change(renameOutcome(definition, id, outcome, value))}
                  className={`${field} font-mono`}
                />
              </div>
            )}
            {!fixed && (
              <button
                type="button"
                aria-label={`Удалить исход ${outcome}`}
                title="Удалить исход"
                onClick={() => change(removeOutcome(definition, id, outcome))}
                className={iconButton}
              >
                <Trash2 size={14} aria-hidden="true" />
              </button>
            )}
          </div>
          <ul aria-label={`Цели исхода ${outcome}`} className="flex flex-wrap gap-1.5">
            {targets.map((target) => (
              <li
                key={target}
                className="flex items-center gap-1 rounded-md bg-active py-0.5 pr-0.5 pl-2 font-mono text-xs"
              >
                {target === END ? 'конец' : target}
                <button
                  type="button"
                  aria-label={`Убрать связь ${outcome} → ${target}`}
                  onClick={() => change(disconnect(definition, id, outcome, target))}
                  className="grid size-5 place-items-center rounded text-muted hover:bg-active hover:text-fg"
                >
                  <X size={12} aria-hidden="true" />
                </button>
              </li>
            ))}
          </ul>
          <SelectBox
            aria-label={`Добавить цель исхода ${outcome}`}
            value=""
            onChange={(event) => change(connect(definition, id, outcome, event.target.value))}
            className="h-8 text-[13px]"
          >
            <option value="">+ куда ведёт…</option>
            {targetChoices(definition, id, outcome).map((target) => (
              <option key={target} value={target}>
                {target === END ? 'конец (end)' : target}
              </option>
            ))}
          </SelectBox>
        </div>
      ))}
      {!fixed && (
        <button
          type="button"
          onClick={() => change(addOutcome(definition, id))}
          className="flex items-center gap-1 self-start text-[13px] text-accent hover:underline"
        >
          <Plus size={13} aria-hidden="true" /> Исход
        </button>
      )}
    </fieldset>
  );
}
