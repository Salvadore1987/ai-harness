import { ShieldQuestionMark } from 'lucide-react';
import { useId, useState } from 'react';
import type { ApprovalAnswer, ApprovalRequest } from '@shared/protocol';
import { approvalDetails, approvalDiff, approvalTitle, visible } from '../../lib/approval';
import { chat, useChat } from '../../store';
import { DiffView } from './DiffView';
import { Markdown } from './Markdown';

/** The open question of the harness above the message field: a tool call or a plan. */
export function ApprovalCard() {
  const approval = useChat((state) => state.approval);
  // Another question starts with an empty comment.
  return approval === null ? null : <Question key={approval.approvalId} approval={approval} />;
}

function Question({ approval }: { approval: ApprovalRequest }) {
  const [comment, setComment] = useState('');
  const titleId = useId();
  const plan = approval.reason === 'plan';
  const { title, warning } = approvalTitle(approval);
  const details = approvalDetails(approval);
  const diff = approvalDiff(approval);
  const answer = (choice: ApprovalAnswer, reason?: string) =>
    chat.getState().answerApproval(choice, reason);
  const button = 'h-8 rounded-lg px-3 text-[13px]';
  const secondary = `${button} border border-border-strong text-fg hover:bg-hover`;

  return (
    <section
      aria-labelledby={titleId}
      className="mb-2 flex flex-col gap-2.5 rounded-xl border border-accent/40 bg-raised px-3.5 py-3"
    >
      <div role="alert" className="flex items-center gap-2">
        <ShieldQuestionMark size={16} aria-hidden="true" className="flex-none text-accent" />
        <h2 id={titleId} className="min-w-0 text-sm font-medium break-words">
          {title}
        </h2>
        {approval.agent !== undefined && (
          <span className="min-w-0 text-[13px] break-words text-muted">
            спрашивает агент {visible(approval.agent)}
          </span>
        )}
        {warning !== '' && <span className="flex-none text-[13px] text-danger">{warning}</span>}
      </div>

      {plan ? (
        <div className="thin-scroll max-h-[45vh] overflow-y-auto">
          <Markdown text={details} live={false} />
        </div>
      ) : (
        <pre className="thin-scroll max-h-60 overflow-auto rounded-md bg-sidebar px-3 py-2 font-mono text-xs leading-[1.55] break-words whitespace-pre-wrap text-fg-soft">
          {details}
        </pre>
      )}
      {diff === '' && <p className="text-[13px] text-muted">Строки файла не меняются</p>}
      {diff !== undefined && diff !== '' && <DiffView diff={visible(diff)} />}

      <form
        className="flex flex-col gap-3"
        onSubmit={(event) => {
          event.preventDefault();
          void answer('reject', comment);
        }}
      >
        <label className="flex flex-col gap-1.5 text-xs text-subtle">
          {plan ? 'Что изменить в плане, если дорабатываете' : 'Причина отказа, если отклоняете'}
          <input
            value={comment}
            onChange={(event) => setComment(event.target.value)}
            className="h-8 rounded-lg border border-border-strong bg-sidebar px-2.5 text-[13px] text-fg outline-none focus:border-muted"
          />
        </label>
        <div className="flex flex-wrap items-center justify-end gap-2">
          <button type="submit" className={secondary}>
            {plan ? 'Доработать' : 'Отклонить'}
          </button>
          {plan && (
            <button type="button" onClick={() => void answer('always_allow')} className={secondary}>
              Выполнять, правки без вопросов
            </button>
          )}
          <button
            type="button"
            onClick={() => void answer('allow')}
            className={`${button} bg-accent font-semibold text-surface hover:bg-accent-hover`}
          >
            {plan ? 'Выполнять, спрашивая о правках' : 'Разрешить'}
          </button>
        </div>
        {approval.alwaysRule !== undefined && (
          <button
            type="button"
            onClick={() => void answer('always_allow')}
            className="min-h-7 w-full rounded-md px-1 text-left text-[13px] text-subtle hover:bg-hover hover:text-fg"
          >
            Разрешать всегда в этом проекте:{' '}
            <span className="font-mono break-all">{visible(approval.alwaysRule)}</span>
          </button>
        )}
      </form>
    </section>
  );
}
