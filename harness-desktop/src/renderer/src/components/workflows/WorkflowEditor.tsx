import { Plus } from 'lucide-react';
import { useEffect, useMemo } from 'react';
import type { WorkflowDefinition, WorkflowNodeType } from '@shared/protocol';
import { WORKFLOW_NAME, addNode, connect, disconnect, updateNode } from '../../lib/workflowEditor';
import { providers, useWorkflows, useWorkspace, workflows } from '../../store';
import { unsaved, type WorkflowEditor as Editor } from '../../store/workflows';
import { SelectBox } from '../SelectBox';
import { NodeForm } from './NodeForm';
import { WorkflowGraph, type GraphEditing } from './WorkflowGraph';

const button =
  'h-8 rounded-lg border border-border-strong bg-raised px-3 hover:bg-active disabled:opacity-40';
const mainButton =
  'h-8 rounded-lg bg-accent px-3 font-semibold text-surface hover:bg-[#f0b56c] disabled:opacity-40';
const field =
  'rounded-lg border border-border-strong bg-[#181818] px-2.5 py-1.5 text-[13px] text-fg';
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
  const actions = workflows.getState();
  const { definition, selected, problems } = editor;
  const isNew = editor.revision === null;
  const nameError = WORKFLOW_NAME.test(definition.name)
    ? null
    : 'Имя — до 64 символов: строчные латинские буквы, цифры и дефис';
  const dirty = unsaved(editor);
  const launchHint =
    isNew || dirty
      ? 'Сначала сохраните workflow'
      : problems.length > 0
        ? 'Сначала исправьте проблемы'
        : null;

  useEffect(() => {
    void providers.getState().refresh();
  }, []);

  // Moves and links go through the store, which reads the latest definition.
  const editing = useMemo<GraphEditing>(() => {
    const current = (): WorkflowDefinition => workflows.getState().editor?.definition ?? definition;
    return {
      problems,
      onMove: (id, position) => actions.changeWorkflow(updateNode(current(), id, { position })),
      onConnect: (source, outcome, target) =>
        actions.changeWorkflow(connect(current(), source, outcome, target)),
      onDisconnect: (source, outcome, target) =>
        actions.changeWorkflow(disconnect(current(), source, outcome, target)),
    };
  }, [problems, actions, definition]);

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
      <header className="app-drag flex min-h-12 flex-none flex-wrap items-center gap-2.5 border-b border-border px-4 py-2">
        <button type="button" onClick={() => actions.closeEditor()} className={button}>
          Назад
        </button>
        <h1 className="truncate font-semibold">{isNew ? 'Новый workflow' : definition.name}</h1>
        <span className="rounded-md bg-active px-2 py-0.5 text-xs text-subtle">
          {editor.scope === 'project' ? 'проект' : 'глобальный'}
        </span>
        <span role="status" className="text-xs text-muted">
          {dirty ? 'не сохранено' : 'сохранено'}
        </span>
        <span className="flex-1" />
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
        {!isNew && (
          <button
            type="button"
            disabled={busy}
            onClick={() =>
              actions.requestDeleteWorkflow({
                name: definition.name,
                scope: editor.scope,
                problems: problems.length,
              })
            }
            className={button}
          >
            Удалить
          </button>
        )}
        <button
          type="button"
          disabled={busy || nameError !== null}
          onClick={() => void actions.saveWorkflow()}
          title="Сохранить (⌘S)"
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
      </header>
      {editor.comments && (
        <p
          role="note"
          className="mx-4 mt-2 rounded-[10px] border border-accent/40 px-3 py-2 text-[13px]"
        >
          В файле есть комментарии YAML. Редактор сохраняет файл целиком, и комментарии пропадут.
        </p>
      )}
      <div className="flex min-h-0 flex-1">
        <div className="min-w-0 flex-1">
          <WorkflowGraph
            definition={definition}
            editing={editing}
            selected={selected}
            onSelect={(id) => actions.selectNode(id)}
            label="Граф workflow"
          />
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
              className="flex flex-col gap-1 rounded-[10px] border border-border bg-raised px-3 py-2 text-[13px] text-danger"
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
      <h2 className="font-semibold">Workflow</h2>
      {isNew && (
        <label className={label}>
          Имя
          <input
            value={definition.name}
            onChange={(event) =>
              actions.changeWorkflow({ ...definition, name: event.target.value })
            }
            aria-invalid={nameError !== null}
            className={`${field} font-mono`}
          />
          {definition.name !== '' && nameError !== null && (
            <span className="text-xs text-danger">{nameError}</span>
          )}
        </label>
      )}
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
