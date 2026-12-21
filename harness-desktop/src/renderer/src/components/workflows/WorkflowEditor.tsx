import { ArrowLeft, Plus } from 'lucide-react';
import { useEffect, useMemo } from 'react';
import type { WorkflowDefinition, WorkflowNodeType } from '@shared/protocol';
import { WORKFLOW_NAME, addNode, connect, disconnect, updateNode } from '../../lib/workflowEditor';
import { providers, useWorkflows, useWorkspace, workflows } from '../../store';
import { unsaved, type WorkflowEditor as Editor } from '../../store/workflows';
import { SelectBox } from '../SelectBox';
import { NodeForm } from './NodeForm';
import { WorkflowGraph, type GraphEditing } from './WorkflowGraph';

const button = 'h-8 rounded-[9px] border border-[#3a3a3a] px-3 hover:bg-active disabled:opacity-40';
const mainButton =
  'h-8 rounded-[9px] bg-accent px-3 font-semibold text-surface hover:bg-[#ebb574] disabled:opacity-40';
const field = 'rounded-[9px] border border-border-strong bg-surface px-2 py-1.5 text-sm text-fg';

const ADD: { type: WorkflowNodeType; text: string }[] = [
  { type: 'agent', text: 'Агент' },
  { type: 'decision', text: 'Решение' },
  { type: 'join', text: 'Ожидание веток' },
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
      <header className="app-drag flex h-12 flex-none items-center gap-3 border-b border-border px-4">
        <button
          type="button"
          aria-label="Закрыть редактор"
          onClick={() => actions.closeEditor()}
          className="grid size-8 place-items-center rounded-lg text-muted hover:bg-active hover:text-fg"
        >
          <ArrowLeft size={16} aria-hidden="true" />
        </button>
        <h1 className="truncate font-semibold">{isNew ? 'Новый workflow' : definition.name}</h1>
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
        <button
          type="button"
          disabled={busy || nameError !== null}
          onClick={() => void actions.saveWorkflow()}
          title="Сохранить (⌘S)"
          className={mainButton}
        >
          Сохранить
        </button>
      </header>
      <div className="flex flex-none flex-wrap items-start gap-3 border-b border-border px-4 py-2">
        {isNew && (
          <label className="flex flex-col gap-1 text-[13px] text-subtle">
            Имя
            <input
              value={definition.name}
              onChange={(event) =>
                actions.changeWorkflow({ ...definition, name: event.target.value })
              }
              aria-invalid={nameError !== null}
              className={`${field} w-52 font-mono`}
            />
            {definition.name !== '' && nameError !== null && (
              <span className="max-w-52 text-xs text-danger">{nameError}</span>
            )}
          </label>
        )}
        <label className="flex min-w-60 flex-1 flex-col gap-1 text-[13px] text-subtle">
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
          <label className="flex flex-col gap-1 text-[13px] text-subtle">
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
      </div>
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
          className="thin-scroll flex w-[360px] flex-none flex-col gap-4 overflow-y-auto border-l border-border p-4"
        >
          {selected !== null && definition.nodes[selected] !== undefined ? (
            <NodeForm key={selected} definition={definition} id={selected} />
          ) : (
            <p className="text-[13px] text-muted">
              Добавьте узел кнопкой сверху и выберите его, чтобы задать модель, промпт и связи.
              Связь можно протянуть мышью от точки исхода внизу узла к другому узлу, а выбранную
              связь удалить клавишей Delete.
            </p>
          )}
          <section aria-labelledby="problems-title" className="flex flex-col gap-1.5">
            <h2 id="problems-title" className="text-[13px] font-semibold">
              {problems.length === 0 ? 'Проблем нет' : `Проблемы: ${String(problems.length)}`}
            </h2>
            {problems.length > 0 && (
              <p className="text-xs text-muted">Сохранить можно и с ними, запустить — нет.</p>
            )}
            <ul className="flex flex-col gap-1">
              {problems.map((problem, index) => (
                <li key={index} className="text-[13px]">
                  {problem.node === undefined || definition.nodes[problem.node] === undefined ? (
                    problem.message
                  ) : (
                    <button
                      type="button"
                      onClick={() => actions.selectNode(problem.node ?? null)}
                      className="text-left hover:underline"
                    >
                      <b>{problem.node}</b>: {problem.message}
                    </button>
                  )}
                </li>
              ))}
            </ul>
          </section>
        </aside>
      </div>
    </div>
  );
}
