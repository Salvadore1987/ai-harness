import { Bot, ChevronRight } from 'lucide-react';
import { useId, useState } from 'react';
import type { AssistantBlock, ToolBlock } from '../../lib/chat';
import { agentAnswer, agentCall, formatDuration } from '../../lib/tools';
import { chat } from '../../store';
import { AssistantBlocks } from './AssistantBlocks';
import { Markdown } from './Markdown';
import { Output, Section, ToolStatus } from './ToolCard';

const numbers = new Intl.NumberFormat('ru-RU');

/** An `agent_run` call: the agent, its task and totals; expands to the feed of its work. */
export function AgentCard({ block }: { block: ToolBlock }) {
  const [open, setOpen] = useState(false);
  // Work of a call from the history, `null` until it is loaded.
  const [stored, setStored] = useState<AssistantBlock[] | null>(null);
  const bodyId = useId();
  const result = block.result;
  const { agent, task } = agentCall(block.arguments);
  const { answer, totals } = agentAnswer(result?.output ?? '');
  const work = block.agent?.blocks ?? stored;
  const writer = result === null ? (block.agent?.writer ?? null) : null;
  const duration = result?.durationMs ?? totals?.durationMs ?? null;

  const toggle = () => {
    setOpen(!open);
    if (!open && work === null) {
      void chat.getState().agentWork(block.callId).then(setStored);
    }
  };

  return (
    <div className="my-2 overflow-hidden rounded-[10px] border border-border bg-raised">
      <button
        type="button"
        aria-expanded={open}
        aria-controls={bodyId}
        onClick={toggle}
        className="flex h-10 w-full items-center gap-2.5 px-3 text-left hover:bg-hover"
      >
        <ChevronRight
          size={14}
          aria-hidden="true"
          className={`flex-none text-muted transition-transform ${open ? 'rotate-90' : ''}`}
        />
        <Bot size={15} aria-hidden="true" className="flex-none text-subtle" />
        <span className="max-w-[40%] flex-none truncate text-[13px] text-fg">
          Агент {agent === '' ? 'без имени' : agent}
        </span>
        <span className="min-w-0 flex-1 truncate text-[12px] text-muted">{task}</span>
        {writer !== null && (
          <span role="status" className="flex-none text-[11.5px] text-accent">
            ждёт записи: {writer}
          </span>
        )}
        {totals !== null && (
          <span
            title={`${numbers.format(totals.promptTokens)} токенов на входе, ${numbers.format(totals.completionTokens)} на выходе`}
            className="flex-none text-[11.5px] text-muted"
          >
            {numbers.format(totals.promptTokens + totals.completionTokens)} ток.
          </span>
        )}
        {duration !== null && (
          <span className="flex-none text-[11.5px] text-muted">{formatDuration(duration)}</span>
        )}
        <ToolStatus block={block} />
      </button>
      {open && (
        <div id={bodyId} className="flex flex-col gap-2.5 border-t border-border px-3 py-2.5">
          {task !== '' && (
            <Section title="Задача">
              <Output text={task} />
            </Section>
          )}
          {work === null ? (
            <p role="status" className="text-[12.5px] text-muted">
              Загрузка работы агента…
            </p>
          ) : work.length > 0 ? (
            <section aria-label={`Работа агента ${agent}`} className="flex flex-col">
              <AssistantBlocks blocks={work} live={result === null} />
            </section>
          ) : (
            result === null && <p className="text-[12.5px] text-muted">Выполняется…</p>
          )}
          {/* The feed ends with the answer: it is shown apart only without a feed. */}
          {result?.ok === true && work?.length === 0 && (
            <Section title="Ответ">
              <Markdown text={answer} live={false} />
            </Section>
          )}
          {result?.ok === false && (
            <Section title="Ошибка">
              <Output text={result.output === '' ? 'Агент остановлен' : result.output} />
            </Section>
          )}
        </div>
      )}
    </div>
  );
}
