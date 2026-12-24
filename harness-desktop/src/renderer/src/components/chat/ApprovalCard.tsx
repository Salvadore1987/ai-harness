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
      className="mb-2 flex flex-col gap-2.5 rounded-2xl border border-accent/40 bg-raised px-3.5 py-3"
    >
      <div role="alert" className="flex items-center gap-2">
        <ShieldQuestionMark size={16} aria-hidden="true" className="flex-none text-accent" />
        <h2 id={titleId} className="min-w-0 text-[13.5px] font-medium break-words">
          {title}
        </h2>
        {approval.agent !== undefined && (
          <span className="min-w-0 text-[12.5px] break-words text-muted">
            спрашивает агент {visible(approval.agent)}
          </span>
        )}
        {warning !== '' && <span className="flex-none text-[12.5px] text-danger">{warning}</span>}
      </div>

      {plan ? (
        <div className="thin-scroll max-h-[45vh] overflow-y-auto">
          <Markdown text={details} live={false} />
        </div>
      ) : (
        <pre className="thin-scroll max-h-60 overflow-auto rounded-md bg-[#181818] px-3 py-2 font-mono text-[12px] leading-[1.55] break-words whitespace-pre-wrap text-fg-soft">
          {details}
        </pre>
      )}
      {diff === '' && <p className="text-[12.5px] text-muted">Строки файла не меняются</p>}
      {diff !== undefined && diff !== '' && <DiffView diff={visible(diff)} />}

      <form
        className="flex flex-wrap items-center gap-2"
        onSubmit={(event) => {
          event.preventDefault();
          void answer('reject', comment);
        }}
      >
        <button
          type="button"
          onClick={() => void answer('allow')}
          className={`${button} bg-accent font-medium text-surface hover:bg-[#ebb574]`}
        >
          {plan ? 'Выполнять, спрашивая о правках' : 'Разрешить'}
        </button>
        {plan && (
          <button type="button" onClick={() => void answer('always_allow')} className={secondary}>
            Выполнять, правки без вопросов
          </button>
        )}
        <div className="flex min-w-72 flex-1 gap-2">
          <input
            aria-label={plan ? 'Что изменить в плане' : 'Причина отказа'}
            placeholder={plan ? 'Что изменить…' : 'Причина отказа, необязательно…'}
            value={comment}
            onChange={(event) => setComment(event.target.value)}
            className="h-8 min-w-0 flex-1 rounded-lg border border-border bg-surface px-2.5 text-[13px] text-fg outline-none placeholder:text-muted focus:border-[#4a4a4a]"
          />
          <button type="submit" className={secondary}>
            {plan ? 'Доработать' : 'Отклонить'}
          </button>
        </div>
        {approval.alwaysRule !== undefined && (
          <button
            type="button"
            onClick={() => void answer('always_allow')}
            className="w-full rounded-md px-1 py-0.5 text-left text-[12.5px] text-subtle hover:bg-hover hover:text-fg"
          >
            Разрешать всегда в этом проекте:{' '}
            <span className="font-mono break-all">{visible(approval.alwaysRule)}</span>
          </button>
        )}
      </form>
    </section>
  );
}
