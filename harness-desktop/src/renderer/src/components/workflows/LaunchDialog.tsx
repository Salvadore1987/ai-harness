import { useEffect, useState } from 'react';
import type { Workflow } from '@shared/protocol';
import { toolLabel } from '../../lib/tools';
import { launchSummary, type FolderAgents } from '../../lib/workflows';
import { useWorkflows, useWorkspace, workflows, workspace } from '../../store';
import { SelectBox } from '../SelectBox';

/** Task of the run and what it will do with the project, before anything is sent. */
export function LaunchDialog({ workflow }: { workflow: Workflow }) {
  const [input, setInput] = useState('');
  const busy = useWorkflows((state) => state.busy);
  const projects = useWorkspace((state) => state.prefs.projects);
  const active = useWorkspace((state) => state.prefs.activeProject);
  // A project workflow is found by name only in its own project; a global one runs in any.
  const choices =
    workflow.scope === 'project' ? projects.filter((item) => item.path === active) : projects;
  const [project, setProject] = useState(
    () => choices.find((item) => item.path === active)?.path ?? choices[0]?.path ?? '',
  );
  // A global workflow gets the agents of the project it runs in.
  const [read, setRead] = useState<{ project: string; agents: FolderAgents }>();
  useEffect(() => {
    if (project === '') {
      return;
    }
    let current = true;
    void workflows
      .getState()
      .agentsOf(project)
      .then((agents) => {
        if (current) {
          setRead({ project, agents });
        }
      });
    return () => {
      current = false;
    };
  }, [project]);
  const actions = workflows.getState();
  if (workflow.definition === undefined) {
    return null;
  }
  const usesAgents = Object.values(workflow.definition.nodes).some(
    (node) => node.agent !== undefined,
  );
  // Nothing starts before the user can see where the agents send the data.
  const reading = usesAgents && project !== '' && read?.project !== project;
  const summary = launchSummary(workflow.definition, read?.project === project ? read.agents : {});
  const warnings = workflow.problems;

  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-black/45 p-5">
      <form
        role="dialog"
        aria-modal="true"
        aria-labelledby="launch-title"
        onKeyDown={(event) => {
          if (event.key === 'Escape') {
            event.preventDefault();
            actions.closeLaunch();
          }
        }}
        onSubmit={(event) => {
          event.preventDefault();
          if (project !== '' && !reading) {
            void actions.launchRun(input.trim(), project);
          }
        }}
        className="flex w-full max-w-lg flex-col gap-3 rounded-[14px] border border-border-strong bg-raised p-5 shadow-2xl shadow-black/50"
      >
        <h2 id="launch-title" className="text-base font-semibold">
          Запустить {workflow.name}
        </h2>
        <div className="flex flex-col gap-1.5 text-[13px] text-subtle">
          <span aria-hidden="true">Проект</span>
          <div className="flex gap-2">
            {choices.length === 0 ? (
              <span role="alert" className="flex-1 self-center text-accent">
                Нет проекта: workflow работает в папке проекта
              </span>
            ) : (
              <SelectBox
                aria-label="Проект"
                value={project}
                onChange={(event) => setProject(event.target.value)}
                title={project}
                className="h-9 min-w-0 flex-1 text-sm text-fg"
              >
                {choices.map((item) => (
                  <option key={item.path} value={item.path}>
                    {item.name}
                  </option>
                ))}
              </SelectBox>
            )}
            {workflow.scope === 'global' && (
              <button
                type="button"
                title="Создать новую папку или выбрать существующую и добавить её как проект"
                onClick={() =>
                  void workspace
                    .getState()
                    .pickProject()
                    .then((path) => {
                      if (path !== null) {
                        setProject(path);
                      }
                    })
                }
                className="h-9 flex-none rounded-[9px] border border-[#3a3a3a] px-3 text-sm text-fg hover:bg-active"
              >
                Новый проект…
              </button>
            )}
          </div>
          {workflow.scope === 'project' && choices.length > 0 && (
            <span className="text-xs text-muted">Workflow проекта запускается только в нём</span>
          )}
        </div>
        <label className="flex flex-col gap-1.5 text-[13px] text-subtle">
          Задача
          <textarea
            autoFocus
            required
            rows={3}
            value={input}
            onChange={(event) => setInput(event.target.value)}
            className="rounded-[9px] border border-border-strong bg-surface p-2 text-sm text-fg"
          />
        </label>
        <section className="rounded-[10px] border border-border p-3" aria-labelledby="launch-data">
          <h3 id="launch-data" className="mb-1 text-[13px] font-semibold">
            Куда уйдут данные проекта
          </h3>
          {summary.providers.length === 0 && (
            <p className="text-[13px] text-muted">Никуда: в workflow нет агентов</p>
          )}
          {summary.providers.map(({ provider, nodes }) => (
            <p key={provider} className="text-[13px]">
              <span className="text-accent">{provider}</span>: {nodes.join(', ')}
            </p>
          ))}
          {usesAgents && (
            <p className="text-xs text-muted">
              Агент узла может вызвать других агентов, и данные уйдут их провайдерам.
            </p>
          )}
        </section>
        <section className="rounded-[10px] border border-border p-3" aria-labelledby="launch-write">
          <h3 id="launch-write" className="mb-1 text-[13px] font-semibold">
            Кто может менять файлы и выполнять команды
          </h3>
          {summary.writers.length === 0 ? (
            <p className="text-[13px] text-muted">Никто: узлы только читают</p>
          ) : (
            summary.writers.map(({ node, tools }) => (
              <p key={node} className="text-[13px] text-accent">
                {node}: {tools.length === 0 && 'все инструменты'}
                {tools.map((tool, index) => (
                  <span key={tool} title={tool}>
                    {index === 0 ? '' : ', '}
                    {toolLabel(tool)}
                  </span>
                ))}
              </p>
            ))
          )}
        </section>
        {warnings.map((problem) => (
          <p key={`${problem.kind}:${problem.node ?? ''}`} className="text-[13px] text-accent">
            {problem.node === undefined ? '' : `${problem.node}: `}
            {problem.message}
          </p>
        ))}
        <p className="text-[13px] text-muted">
          Узлы вызывают инструменты без вопросов. Пока агенты работают, писать в чат нельзя; запуск
          можно отменить и продолжить.
        </p>
        <div className="flex justify-end gap-2">
          <button
            type="button"
            onClick={() => actions.closeLaunch()}
            className="h-9 rounded-[9px] border border-[#3a3a3a] px-3.5 hover:bg-active"
          >
            Отмена
          </button>
          <button
            type="submit"
            disabled={busy || reading || input.trim() === '' || project === ''}
            className="h-9 rounded-[9px] bg-accent px-3.5 font-semibold text-surface hover:bg-[#ebb574] disabled:opacity-40"
          >
            Запустить
          </button>
        </div>
      </form>
    </div>
  );
}
