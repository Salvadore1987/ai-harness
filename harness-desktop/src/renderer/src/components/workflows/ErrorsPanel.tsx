import type { WorkflowRun } from '@shared/protocol';
import {
  failureExplanation,
  failureWords,
  times,
  type FailureExplanation,
  type RunFailure,
} from '../../lib/workflows';
import { workflows } from '../../store';

/** Failures of a node, the newest first: the one that stopped the run, then those it passed. */
export function ErrorsPanel({ run, failures }: { run: WorkflowRun; failures: RunFailure[] }) {
  return (
    <div className="flex flex-col gap-5">
      {failures.map((failure) => (
        <FailureEntry key={failure.visit} run={run} failure={failure} />
      ))}
    </div>
  );
}

/** A failure: the reason in words and, for the current one, who sent the node back and advice. */
function FailureEntry({ run, failure }: { run: WorkflowRun; failure: RunFailure }) {
  const { nodeId, current } = failure;
  const explanation: FailureExplanation =
    (current ? failureExplanation(run, nodeId) : null) ?? failureWords(failure.reason);
  const { loop, visits } = explanation;
  const kept = Object.entries(run.nodes)
    .filter(([, state]) => state.status === 'completed')
    .map(([id]) => id);

  return (
    <article
      role={current ? 'alert' : undefined}
      aria-label={`${nodeId}, посещение ${String(failure.visit)}`}
      className={`flex flex-col gap-3 text-[13px] text-fg-soft ${
        current ? '' : 'border-t border-border pt-4'
      }`}
    >
      <div className="flex flex-col gap-1.5">
        {!current && (
          <span className="text-xs text-muted">
            Посещение {failure.visit}, пройдено продолжением
          </span>
        )}
        <h3 className={current ? 'text-base font-semibold text-danger' : 'font-semibold text-fg'}>
          {explanation.title}
        </h3>
        {visits !== undefined && (
          <p>
            Узел выполнялся {times(visits.done)}, лимит maxVisits равен {visits.limit}.
          </p>
        )}
        {loop !== undefined && (
          <>
            <p>
              Последним его вернул <b>{loop.node}</b> с исходом <b>{loop.outcome}</b>
              {loop.answer === '' ? '.' : ':'}
            </p>
            {loop.answer !== '' && (
              <blockquote className="rounded-lg bg-sidebar px-3 py-2.5 break-words whitespace-pre-wrap">
                {loop.answer}
              </blockquote>
            )}
          </>
        )}
      </div>
      {current && (
        <>
          <div>
            <h4 className="font-semibold text-fg">Что сделать</h4>
            <p>{explanation.hint}</p>
          </div>
          <p className="text-muted">
            {kept.length > 0 && `Ответы ${kept.join(', ')} сохранены. `}
            Продолжение запустит заново только {nodeId}.
          </p>
        </>
      )}
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        {loop !== undefined && (
          <button
            type="button"
            onClick={() => workflows.getState().select(loop.node)}
            className="h-8 rounded-lg border border-border-strong px-3 text-fg hover:bg-active"
          >
            Открыть {loop.node}
          </button>
        )}
        <details className="min-w-0 open:w-full">
          <summary className="flex h-8 w-fit cursor-pointer items-center text-accent hover:underline">
            Подробности
          </summary>
          <p className="break-words whitespace-pre-wrap text-muted">{failure.message}</p>
        </details>
      </div>
    </article>
  );
}
