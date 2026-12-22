import type { WorkflowRun } from '@shared/protocol';
import {
  failureExplanation,
  failureWords,
  resumable,
  times,
  type FailureExplanation,
  type RunFailure,
} from '../../lib/workflows';
import { useWorkflows, workflows } from '../../store';

const mainButton =
  'h-8 rounded-lg bg-accent px-3 font-semibold text-surface hover:bg-[#f0b56c] disabled:opacity-40';

/** Every failure of a run, the newest first, beside the panel of the selected node. */
export function ErrorsPanel({ run, failures }: { run: WorkflowRun; failures: RunFailure[] }) {
  return (
    <section
      aria-label="Ошибки"
      className="thin-scroll flex w-[340px] flex-none flex-col gap-3 overflow-y-auto border-l border-border px-4 py-3.5"
    >
      <div className="flex items-center justify-between">
        <h2 className="font-semibold text-danger">Ошибки</h2>
        <button
          type="button"
          aria-label="Скрыть панель ошибок"
          onClick={() => workflows.getState().showErrors(false)}
          className="rounded px-1.5 text-muted hover:bg-active hover:text-fg"
        >
          ✕
        </button>
      </div>
      {failures.map((failure) => (
        <FailureEntry
          key={`${failure.nodeId}-${String(failure.visit)}`}
          run={run}
          failure={failure}
        />
      ))}
    </section>
  );
}

/** A failure: the reason in words, advice and, for the current one, the loop and the resume. */
function FailureEntry({ run, failure }: { run: WorkflowRun; failure: RunFailure }) {
  const busy = useWorkflows((state) => state.busy);
  const { nodeId } = failure;
  const explanation: FailureExplanation =
    (failure.current ? failureExplanation(run, nodeId) : null) ?? failureWords(failure.reason);
  const { loop, visits } = explanation;
  const kept = Object.entries(run.nodes)
    .filter(([, state]) => state.status === 'completed')
    .map(([id]) => id);

  return (
    <article
      role={failure.current ? 'alert' : undefined}
      aria-label={`${nodeId}, посещение ${String(failure.visit)}`}
      className={`flex flex-col gap-1.5 rounded-[10px] border bg-raised px-3 py-2 text-[13px] ${
        failure.current ? 'border-danger/60' : 'border-border opacity-80'
      }`}
    >
      <button
        type="button"
        onClick={() => workflows.getState().select(nodeId)}
        className="self-start font-mono text-xs text-muted hover:text-fg hover:underline"
      >
        {nodeId} · посещение {failure.visit}
        {failure.current ? '' : ' · пройдено продолжением'}
      </button>
      <b className="text-danger">{explanation.title}</b>
      {visits !== undefined && (
        <p>
          {nodeId} выполнялся {times(visits.done)}, лимит maxVisits — {visits.limit}.
        </p>
      )}
      {loop !== undefined && (
        <>
          <p>
            Последним его вернул <b>{loop.node}</b> с исходом <b>{loop.outcome}</b>
            {loop.answer === '' ? '.' : ':'}
          </p>
          {loop.answer !== '' && (
            <blockquote className="border-l-2 border-border-strong pl-2 whitespace-pre-wrap text-muted">
              {loop.answer}
            </blockquote>
          )}
          <button
            type="button"
            onClick={() => workflows.getState().select(loop.node)}
            className="self-start text-accent hover:underline"
          >
            Открыть {loop.node}
          </button>
        </>
      )}
      <p className="text-muted">{explanation.hint}</p>
      <details className="text-xs text-muted">
        <summary className="cursor-pointer">Подробности</summary>
        {failure.message}
      </details>
      {failure.current && resumable(run.status) && (
        <>
          <p>
            Продолжение запустит заново только <b>{nodeId}</b>
            {kept.length === 0 ? '.' : `. Ответы ${kept.join(', ')} сохранены.`}
          </p>
          <button
            type="button"
            disabled={busy}
            onClick={() => void workflows.getState().resume()}
            className={`${mainButton} self-start`}
          >
            Продолжить с {nodeId}
          </button>
        </>
      )}
    </article>
  );
}
