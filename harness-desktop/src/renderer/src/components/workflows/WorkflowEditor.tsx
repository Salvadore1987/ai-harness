import { Plus, Trash2 } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import type { WorkflowDefinition, WorkflowNodeType } from '@shared/protocol';
import {
  addNode,
  connect,
  disconnect,
  formatWorkflow,
  normalizeName,
  parseWorkflow,
  updateNode,
  workflowNameError,
} from '../../lib/workflowEditor';
import { providers, useWorkflows, useWorkspace, workflows } from '../../store';
import { unsaved, type WorkflowEditor as Editor } from '../../store/workflows';
import { BackButton } from '../BackButton';
import { RowMenu } from '../RowMenu';
import { SelectBox } from '../SelectBox';
import { NodeForm } from './NodeForm';
import { WorkflowGraph, type GraphEditing } from './WorkflowGraph';

const button =
  'h-8 flex-none rounded-lg border border-border-strong bg-raised px-3 hover:bg-active disabled:opacity-40';
const mainButton =
  'h-8 flex-none rounded-lg bg-accent px-3 font-semibold text-surface hover:bg-accent-hover disabled:opacity-40';
const field = 'rounded-lg border border-border-strong bg-sidebar px-2.5 py-1.5 text-[13px] text-fg';
const label = 'flex flex-col gap-1 text-xs text-muted';

const ADD: { type: WorkflowNodeType; text: string }[] = [
  { type: 'agent', text: 'Агент' },
  { type: 'decision', text: 'Решение' },
  { type: 'join', text: 'join' },
];

/** The editor: the canvas, the form of the selected node and the problems of the graph. */
export function WorkflowEditor({ editor }: { editor: Editor }) {
  const busy = useWorkflows((state) => state.busy);
  const hasProject = useWorkspace((state) => state.prefs.activeProject !== null);
  const agents = useWorkflows((state) => state.agents);
  const actions = workflows.getState();
  const { definition, selected, problems } = editor;
  const isNew = editor.revision === null;
  const nameError = workflowNameError(definition.name);
  const { view } = editor;
  const dirty = unsaved(editor);
  const launchHint =
    isNew || dirty
      ? 'Сначала сохраните сценарий'
      : problems.length > 0
        ? 'Сначала исправьте проблемы'
        : null;

  useEffect(() => {
    void providers.getState().refresh();
  }, []);
  // Agents are edited on another screen: every return to the editor reads them again.
  useEffect(() => {
    void workflows.getState().refreshAgents();
  }, [editor.cwd]);

  // Moves and links go through the store, which reads the latest definition.
  const editing = useMemo<GraphEditing>(() => {
    const current = (): WorkflowDefinition => workflows.getState().editor?.definition ?? definition;
    return {
      agents,
      problems,
      onMove: (id, position) => actions.changeWorkflow(updateNode(current(), id, { position })),
      onConnect: (source, outcome, target) =>
        actions.changeWorkflow(connect(current(), source, outcome, target)),
      onDisconnect: (source, outcome, target) =>
        actions.changeWorkflow(disconnect(current(), source, outcome, target)),
    };
  }, [agents, problems, actions, definition]);

  function add(type: WorkflowNodeType): void {
    const added = addNode(definition, type);
    actions.changeWorkflow(added.definition);
    actions.selectNode(added.id);
  }

  return (
    <div
      className="flex min-h-0 flex-1 flex-col"
      onKeyDown={(event) => {
        if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 's') {
          event.preventDefault();
          if (nameError === null && !busy) {
            void actions.saveWorkflow();
          }
        }
      }}
    >
      <header className="app-drag flex h-12 flex-none items-center gap-2.5 border-b border-border px-4">
        <BackButton onClick={() => actions.closeEditor()} />
        <h1 className="min-w-0 truncate font-semibold">
          {isNew ? 'Новый сценарий' : definition.name}
        </h1>
        <span className="flex-none rounded-md bg-active px-2 py-0.5 text-xs text-subtle">
          {editor.scope === 'project' ? 'проект' : 'глобальный'}
        </span>
        <span role="status" className="flex-none text-xs text-muted">
          {dirty ? 'не сохранено' : 'сохранено'}
        </span>
        {nameError !== null && (
          <button
            type="button"
            onClick={() => actions.selectNode(null)}
            className="min-w-0 truncate text-xs text-danger hover:underline"
          >
            {nameError}
          </button>
        )}
        <span className="flex-1" />
        <button
          type="button"
          disabled={busy || nameError !== null}
          onClick={() => void actions.saveWorkflow()}
          title={nameError ?? 'Сохранить, можно и черновик с проблемами (⌘S)'}
          className={button}
        >
          Сохранить
        </button>
        <button
          type="button"
          disabled={busy || isNew || dirty || problems.length > 0}
          title={launchHint ?? undefined}
          onClick={() =>
            void actions.prepareLaunch({
              name: definition.name,
              scope: editor.scope,
              problems: problems.length,
            })
          }
          className={mainButton}
        >
          Запустить
        </button>
        {!isNew && (
          <RowMenu
            label="Действия со сценарием"
            alwaysVisible
            items={[
              {
                label: 'Удалить…',
                icon: <Trash2 size={14} />,
                danger: true,
                onSelect: () =>
                  actions.requestDeleteWorkflow({
                    name: definition.name,
                    scope: editor.scope,
                    problems: problems.length,
                  }),
              },
            ]}
          />
        )}
      </header>
      {editor.comments && (
        <p
          role="note"
          className="mx-4 mt-2 rounded-lg border border-accent/40 px-3 py-2 text-[13px]"
        >
          В файле есть комментарии YAML. Редактор сохраняет файл целиком, и комментарии пропадут.
        </p>
      )}
      <div className="flex min-h-0 flex-1">
        <div className="relative min-w-0 flex-1">
          {view === 'graph' && (
            <div className="absolute top-3 left-3 z-10 flex gap-1.5 text-[13px]">
              {ADD.map(({ type, text }) => (
                <button
                  key={type}
                  type="button"
                  onClick={() => add(type)}
                  className={`${button} flex items-center gap-1`}
                >
                  <Plus size={14} aria-hidden="true" />
                  {text}
                </button>
              ))}
            </div>
          )}
          {view === 'graph' ? (
            <WorkflowGraph
              definition={definition}
              editing={editing}
              selected={selected}
              onSelect={(id) => actions.selectNode(id)}
              label="Граф сценария"
            />
          ) : (
            <YamlView definition={definition} />
          )}
          <div
            role="tablist"
            aria-label="Вид"
            className="absolute right-3 bottom-3 z-10 flex rounded-lg border border-border-strong bg-raised p-0.5 text-xs"
          >
            {(
              [
                ['graph', 'Граф'],
                ['yaml', 'YAML'],
              ] as const
            ).map(([value, text]) => (
              <button
                key={value}
                type="button"
                role="tab"
                aria-selected={view === value}
                onClick={() => actions.setView(value)}
                className={`rounded-md px-3 py-1.5 ${
                  view === value ? 'bg-active text-fg' : 'text-muted hover:text-fg'
                }`}
              >
                {text}
              </button>
            ))}
          </div>
        </div>
        <aside
          aria-label="Свойства"
          className="thin-scroll flex w-[370px] flex-none flex-col gap-3 overflow-y-auto border-l border-border px-4 py-3.5"
        >
          {problems.length === 0 ? (
            <p aria-live="polite" className="text-ok">
              Проблем нет, можно запускать
            </p>
          ) : (
            <ul
              aria-live="polite"
              aria-label="Проблемы"
              className="flex flex-col gap-1 rounded-lg border border-border bg-raised px-3 py-2 text-[13px] text-danger"
            >
              {problems.map((problem, index) => (
                <li key={index}>
                  {problem.node === undefined || definition.nodes[problem.node] === undefined ? (
                    problem.message
                  ) : (
                    <button
                      type="button"
                      onClick={() => actions.selectNode(problem.node ?? null)}
                      className="text-left hover:underline"
                    >
                      {problem.node}: {problem.message}
                    </button>
                  )}
                </li>
              ))}
            </ul>
          )}
          {selected !== null && definition.nodes[selected] !== undefined ? (
            <NodeForm key={selected} definition={definition} id={selected} />
          ) : (
            <WorkflowFields editor={editor} nameError={nameError} hasProject={hasProject} />
          )}
        </aside>
      </div>
    </div>
  );
}

/** Fields of the workflow itself, shown while no node is selected. */
function WorkflowFields({
  editor,
  nameError,
  hasProject,
}: {
  editor: Editor;
  nameError: string | null;
  hasProject: boolean;
}) {
  const actions = workflows.getState();
  const { definition } = editor;
  const isNew = editor.revision === null;
  return (
    <div className="flex flex-col gap-3">
      <h2 className="font-semibold">Сценарий</h2>
      <label className={label}>
        Имя
        <input
          value={definition.name}
          onChange={(event) =>
            actions.changeWorkflow({ ...definition, name: normalizeName(event.target.value) })
          }
          aria-invalid={nameError !== null}
          className={`${field} font-mono`}
        />
        {nameError !== null ? (
          <span className="text-xs text-danger">{nameError}</span>
        ) : (
          !isNew &&
          definition.name !== editor.saved.name && (
            <span className="text-xs text-muted">
              При сохранении файл {editor.saved.name} переименуется
            </span>
          )
        )}
      </label>
      <label className={label}>
        Описание
        <input
          value={definition.description ?? ''}
          onChange={(event) => {
            const next: WorkflowDefinition = { ...definition, description: event.target.value };
            if (next.description === '') {
              delete next.description;
            }
            actions.changeWorkflow(next);
          }}
          className={field}
        />
      </label>
      {isNew && (
        <label className={label}>
          Где хранить
          <SelectBox
            value={editor.scope}
            onChange={(event) => actions.setScope(event.target.value as Editor['scope'])}
            className="h-8 text-sm"
          >
            {hasProject && <option value="project">в проекте</option>}
            <option value="global">глобально</option>
          </SelectBox>
        </label>
      )}
      <p className="text-[13px] text-muted">
        Выберите узел на холсте, чтобы задать модель, промпт и исходы. Связь можно протянуть мышью
        от точки исхода внизу узла к другому узлу, а выбранную связь удалить клавишей Delete.
      </p>
    </div>
  );
}

/** The workflow as YAML: valid text changes the workflow, invalid text waits with its error. */
function YamlView({ definition }: { definition: WorkflowDefinition }) {
  const [draft, setDraft] = useState<{ text: string; from: WorkflowDefinition }>(() => ({
    text: formatWorkflow(definition),
    from: definition,
  }));
  const [error, setError] = useState<string | null>(null);
  // A change from elsewhere (an undo, a reload) replaces the text.
  if (draft.from !== definition) {
    setDraft({ text: formatWorkflow(definition), from: definition });
    setError(null);
  }

  function change(text: string): void {
    const parsed = parseWorkflow(text);
    if (parsed.ok) {
      setDraft({ text, from: parsed.definition });
      setError(null);
      workflows.getState().changeWorkflow(parsed.definition);
    } else {
      setDraft({ text, from: definition });
      setError(parsed.error);
    }
  }

  return (
    <div className="flex h-full flex-col">
      <textarea
        aria-label="YAML сценария"
        value={draft.text}
        spellCheck={false}
        onChange={(event) => change(event.target.value)}
        className="thin-scroll min-h-0 flex-1 resize-none bg-sidebar px-4 py-3 pb-14 font-mono text-[13px] leading-5 text-fg outline-none"
      />
      {error !== null && (
        <p role="alert" className="border-t border-border px-4 py-2 pr-40 text-xs text-danger">
          YAML не применён: {error}
        </p>
      )}
    </div>
  );
}
