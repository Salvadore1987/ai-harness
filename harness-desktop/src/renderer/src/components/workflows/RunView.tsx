import { Trash2, X } from 'lucide-react';
import { useState } from 'react';
import type { WorkflowRun } from '@shared/protocol';
import {
  RUN_TONE,
  failedNode,
  runFailures,
  nodeFeed,
  nodeStatus,
  resumable,
  runProgress,
  resumeText,
  runStatusText,
  stagesText,
} from '../../lib/workflows';
import { settleTools } from '../../lib/chat';
import { formatDuration } from '../../lib/tools';
import { useWorkflows, workflows } from '../../store';
import { BackButton } from '../BackButton';
import { AssistantBlocks } from '../chat/AssistantBlocks';
import { Markdown } from '../chat/Markdown';
import { RowMenu } from '../RowMenu';
import { ErrorsPanel } from './ErrorsPanel';
import { WorkflowGraph } from './WorkflowGraph';

const button =
  'h-8 rounded-lg border border-border-strong bg-raised px-3 hover:bg-active disabled:opacity-40';
const mainButton =
  'h-8 rounded-lg bg-accent px-3 font-semibold text-surface hover:bg-accent-hover disabled:opacity-40';
const TONE = { ok: 'text-ok', run: 'text-accent', bad: 'text-danger', muted: 'text-muted' };
const tokens = new Intl.NumberFormat('ru-RU');

/** A run: the graph with node states and one panel, of the selected node. */
export function RunView({ run }: { run: WorkflowRun }) {
  const selected = useWorkflows((state) => state.selected);
  const busy = useWorkflows((state) => state.busy);
  const actions = workflows.getState();
  const stopped = run.status !== 'running' && run.status !== 'waiting';
  const { stages, done, total } = runProgress(run);
  const failed = failedNode(run);
  const showResult = run.status === 'completed' && run.result !== undefined;

  return (
    <>
      <header className="app-drag flex h-12 flex-none items-center gap-2.5 border-b border-border px-4">
        <BackButton onClick={() => actions.closeRun()} />
        <h1 className="max-w-[40%] flex-none truncate font-semibold" title={`Задача: ${run.input}`}>
          {run.workflowName}
        </h1>
        <span
          role="status"
          className={`flex min-w-0 items-center gap-2 text-[13px] ${RUN_TONE[run.status]}`}
        >
          <span aria-hidden="true" className="size-2 flex-none rounded-full bg-current" />
          <span className="truncate">
            {failed === undefined
              ? [runStatusText(run.status), stages.join(', ')].filter(Boolean).join(': ')
              : `Остановлен на ${failed}`}
          </span>
        </span>
        <span
          role="progressbar"
          aria-label="Выполнено"
          aria-valuenow={done}
          aria-valuemin={0}
          aria-valuemax={total}
          aria-valuetext={stagesText(done, total)}
          className="flex-none text-[13px] text-subtle"
        >
          {stagesText(done, total)}
        </span>
        <span className="flex-1" />
        {resumable(run.status) && (
          <button
            type="button"
            disabled={busy}
            onClick={() => void actions.resume()}
            className={`${mainButton} max-w-60 flex-none truncate`}
          >
            {resumeText(failed)}
          </button>
        )}
        {!stopped && (
          <button
            type="button"
            disabled={busy}
            onClick={() => void actions.cancel()}
            className={`${button} flex-none`}
          >
            Отменить
          </button>
        )}
        {stopped && (
          <RowMenu
            label="Действия с запуском"
            alwaysVisible
            items={[
              {
                label: 'Удалить запуск…',
                icon: <Trash2 size={14} />,
                danger: true,
                onSelect: () => actions.requestDeleteRun(run),
              },
            ]}
          />
        )}
      </header>
      <div className="flex min-h-0 flex-1">
        <div className="min-w-0 flex-1">
          <WorkflowGraph
            definition={run.definition}
            states={run.nodes}
            selected={selected}
            onSelect={(id) => actions.select(id)}
            label="Граф запуска"
          />
        </div>
        {(selected !== null || showResult) && (
          <section
            aria-label="Узел"
            className="flex w-[380px] flex-none flex-col border-l border-border max-[1099px]:w-[340px]"
          >
            {selected === null ? (
              <>
                <h2 className="flex h-12 flex-none items-center border-b border-border px-4 font-semibold">
                  Результат
                </h2>
                <div className="thin-scroll min-h-0 flex-1 overflow-y-auto p-4">
                  <Markdown text={run.result ?? ''} live={false} />
                </div>
              </>
            ) : (
              <NodePanel key={selected} run={run} nodeId={selected} />
            )}
          </section>
        )}
      </div>
    </>
  );
}

/** The selected node: why it failed and what it answered, in tabs when there is both. */
function NodePanel({ run, nodeId }: { run: WorkflowRun; nodeId: string }) {
  const events = useWorkflows((state) => state.events);
  const errorsOpen = useWorkflows((state) => state.errorsOpen);
  const actions = workflows.getState();
  const failures = runFailures(run, events).filter((failure) => failure.nodeId === nodeId);
  const tab = failures.length > 0 && errorsOpen ? 'error' : 'answer';
  return (
    <>
      <div className="flex h-12 flex-none items-center gap-2 border-b border-border pr-2 pl-4">
        <h2 className="max-w-[45%] truncate font-semibold" title={nodeId}>
          {nodeId}
        </h2>
        {failures.length > 0 && (
          <div role="tablist" aria-label="Что показать об узле" className="flex gap-0.5">
            {(
              [
                ['error', failures.length > 1 ? `Ошибки ${String(failures.length)}` : 'Ошибка'],
                ['answer', 'Ответ'],
              ] as const
            ).map(([id, text]) => (
              <button
                key={id}
                type="button"
                role="tab"
                aria-selected={tab === id}
                aria-controls="run-node-body"
                onClick={() => actions.showErrors(id === 'error')}
                className={`h-8 rounded-lg px-2.5 text-[13px] ${
                  tab === id ? 'bg-active text-fg' : 'text-subtle hover:bg-hover hover:text-fg'
                }`}
              >
                {text}
              </button>
            ))}
          </div>
        )}
        <span className="flex-1" />
        <button
          type="button"
          aria-label="Закрыть панель узла"
          title="Закрыть панель"
          onClick={() => actions.select(null)}
          className="grid size-8 flex-none place-items-center rounded-lg text-subtle hover:bg-active hover:text-fg"
        >
          <X size={16} aria-hidden="true" />
        </button>
      </div>
      <div
        id="run-node-body"
        role={failures.length > 0 ? 'tabpanel' : undefined}
        aria-label={failures.length > 0 ? (tab === 'error' ? 'Ошибка' : 'Ответ') : undefined}
        className="thin-scroll min-h-0 flex-1 overflow-y-auto p-4"
      >
        {tab === 'error' ? (
          <ErrorsPanel run={run} failures={failures} />
        ) : (
          <NodeAnswer run={run} nodeId={nodeId} />
        )}
      </div>
    </>
  );
}

function NodeAnswer({ run, nodeId }: { run: WorkflowRun; nodeId: string }) {
  const events = useWorkflows((state) => state.events);
  const node = run.definition.nodes[nodeId];
  const state = run.nodes[nodeId];
  const status = nodeStatus(state);
  const result = run.status === 'completed' && run.result !== undefined && (
    <div className="mb-4 rounded-lg border border-ok/40 p-3">
      <h3 className="mb-1 text-[13px] font-semibold text-ok">Результат</h3>
      <Markdown text={run.result} live={false} />
    </div>
  );
  if (node === undefined) {
    return (
      <>
        {result}
        <p className="text-muted">Ответ последнего узла становится результатом запуска.</p>
      </>
    );
  }
  const live = state?.status === 'running';
  const feed = nodeFeed(events, nodeId);
  // Nothing runs in a stopped node.
  const blocks = live ? feed : settleTools(feed);

  return (
    <div className="flex flex-col gap-2">
      {result}
      <p className="flex flex-wrap items-baseline gap-x-2 text-[13px]">
        <span className={TONE[status.tone]}>{status.text}</span>
        {node.type === 'agent' && (
          <span className="font-mono text-xs break-all text-muted">
            {node.agent === undefined
              ? [node.provider, node.model].filter(Boolean).join(' / ')
              : `агент ${node.agent}`}
          </span>
        )}
      </p>
      {state === undefined && <p className="text-muted">Узел ещё не запускался.</p>}
      {state?.status === 'waiting' && <Decision run={run} nodeId={nodeId} />}
      {node.type === 'decision' && state?.status === 'completed' && (
        <p className="text-[13px]">
          Вы выбрали <b>{state.outcome}</b>
          {state.answer === undefined || state.answer === '' ? '' : `: ${state.answer}`}
        </p>
      )}
      <div className="flex flex-col">
        <AssistantBlocks blocks={blocks} live={live} />
      </div>
      {state?.promptTokens !== undefined && (
        <p className="text-xs text-muted">
          {tokens.format(state.promptTokens)} токенов на входе,{' '}
          {tokens.format(state.completionTokens ?? 0)} на выходе
          {state.durationMs === undefined ? '' : ` · ${formatDuration(state.durationMs)}`}
        </p>
      )}
    </div>
  );
}

/** Question of a decision node, its outcomes and an optional comment for the next nodes. */
function Decision({ run, nodeId }: { run: WorkflowRun; nodeId: string }) {
  const [comment, setComment] = useState('');
  const busy = useWorkflows((state) => state.busy);
  const outcomes = Object.entries(run.definition.nodes[nodeId]?.outcomes ?? {});
  const question = run.nodes[nodeId]?.question ?? '';

  return (
    <div className="flex flex-col gap-2">
      <div className="rounded-lg border border-border bg-raised px-3 py-2">
        <Markdown text={question} live={false} />
      </div>
      <label className="flex flex-col gap-1.5 text-[13px] text-subtle">
        Комментарий (необязательно)
        <textarea
          rows={3}
          value={comment}
          onChange={(event) => setComment(event.target.value)}
          className="rounded-lg border border-border-strong bg-surface p-2 text-sm text-fg"
        />
      </label>
      <div className="flex flex-wrap gap-2">
        {outcomes.map(([outcome], index) => (
          <button
            key={outcome}
            type="button"
            disabled={busy}
            onClick={() => void workflows.getState().decide(nodeId, outcome, comment)}
            className={index === 0 ? mainButton : button}
          >
            {outcome}
          </button>
        ))}
      </div>
      <p className="text-xs text-muted">
        {outcomes.map(([outcome, targets]) => `${outcome} → ${targets.join(', ')}`).join(', ')}.
        Комментарий увидит следующий узел, если в его промпте есть {`{{${nodeId}}}`}.
      </p>
    </div>
  );
}
