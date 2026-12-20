import { AlertCircle, Download, RotateCcw } from 'lucide-react';
import { Fragment, useEffect, useState } from 'react';
import { answerText, type AssistantEntry } from '../../lib/chat';
import { KNOWLEDGE_TOOL } from '../../lib/knowledge';
import { relativeTime } from '../../lib/time';
import { formatDuration, SKILL_TOOL } from '../../lib/tools';
import { chat, useWorkspace } from '../../store';
import { CopyButton } from './CopyButton';
import { KnowledgeSources } from './KnowledgeSources';
import { Markdown } from './Markdown';
import { MemoryNotice } from './MemoryNotice';
import { SkillNotice } from './SkillNotice';
import { ThinkingBlock } from './ThinkingBlock';
import { ToolCard } from './ToolCard';

interface AssistantMessageProps {
  entry: AssistantEntry;
  /** Another turn is running: retry and save wait for it. */
  turnRunning: boolean;
  /** Only the latest answer can be saved: `answer.save` takes it from the history. */
  canSave: boolean;
}

const ENDINGS: Partial<Record<AssistantEntry['phase'], string>> = {
  cancelled: 'Ход остановлен',
  interrupted: 'Ход прерван',
};

/** Assistant turn: thinking, text and tool cards in order, then the actions row. */
export function AssistantMessage({ entry, turnRunning, canSave }: AssistantMessageProps) {
  const live = entry.phase === 'streaming';
  const showThinking = useWorkspace((state) => state.prefs.settings.showThinking);
  const empty = entry.blocks.every((block) => block.type === 'thinking' && !showThinking);

  return (
    <article className="group flex flex-col" aria-busy={live}>
      {entry.blocks.map((block, index) => {
        const last = index === entry.blocks.length - 1;
        if (block.type === 'thinking') {
          if (!showThinking) {
            return null;
          }
          return (
            <ThinkingBlock
              // Remounts when the turn ends, so the block collapses.
              key={`${String(index)}-${live ? 'live' : 'done'}`}
              text={block.text}
              live={live}
              active={live && last}
            />
          );
        }
        if (block.type === 'memory') {
          return <MemoryNotice key={index} block={block} />;
        }
        if (block.type === 'tool' && block.name === SKILL_TOOL) {
          return <SkillNotice key={block.callId === '' ? index : block.callId} block={block} />;
        }
        if (block.type === 'tool') {
          return (
            <Fragment key={block.callId === '' ? index : block.callId}>
              <ToolCard block={block} />
              {block.name === KNOWLEDGE_TOOL && block.result?.ok === true && (
                <KnowledgeSources output={block.result.output} />
              )}
            </Fragment>
          );
        }
        // Blocks only grow at the end, so the position is a stable key.
        return <Markdown key={index} text={block.text} live={live && last} />;
      })}

      {live && empty && <Waiting />}

      {entry.phase === 'failed' && (
        <div
          role="alert"
          className="my-2 flex items-start gap-2 rounded-[10px] border border-danger/40 bg-danger/10 px-3 py-2 text-[13px] text-[#f5b3a4]"
        >
          <AlertCircle size={15} aria-hidden="true" className="mt-px flex-none" />
          <span>{entry.error ?? 'Ход завершился ошибкой'}</span>
        </div>
      )}
      {ENDINGS[entry.phase] !== undefined && (
        <p className="my-2 text-[13px] text-muted">{ENDINGS[entry.phase]}</p>
      )}

      {!live && <Actions entry={entry} turnRunning={turnRunning} canSave={canSave} />}
    </article>
  );
}

function Waiting() {
  return (
    <div className="flex h-7 items-center gap-1" role="status" aria-label="Ожидание ответа">
      {[0, 150, 300].map((delay) => (
        <span
          key={delay}
          className="size-1.5 animate-pulse rounded-full bg-muted"
          style={{ animationDelay: `${String(delay)}ms` }}
        />
      ))}
    </div>
  );
}

function Actions({ entry, turnRunning, canSave }: AssistantMessageProps) {
  const hasText = answerText(entry) !== '';
  const now = useNow(entry.finishedAt !== null);
  const time = entry.finishedAt === null ? null : relativeTime(entry.finishedAt, now);
  const button =
    'grid size-7 place-items-center rounded-md text-muted hover:bg-hover hover:text-fg disabled:pointer-events-none disabled:opacity-40';

  return (
    <div className="mt-1 flex h-8 items-center gap-0.5 opacity-60 transition-opacity group-hover:opacity-100 focus-within:opacity-100">
      {hasText && (
        <CopyButton
          onCopy={() => chat.getState().copyAnswer(entry.key)}
          label="Копировать ответ"
          className="size-7 justify-center"
        />
      )}
      <button
        type="button"
        aria-label="Повторить запрос"
        title="Повторить запрос"
        disabled={turnRunning}
        onClick={() => void chat.getState().retry(entry.key)}
        className={button}
      >
        <RotateCcw size={14} aria-hidden="true" />
      </button>
      {canSave && hasText && (
        <button
          type="button"
          aria-label="Сохранить ответ в файл"
          title="Сохранить ответ в файл"
          disabled={turnRunning}
          onClick={() => void chat.getState().saveAnswer()}
          className={button}
        >
          <Download size={14} aria-hidden="true" />
        </button>
      )}
      {(time !== null || entry.durationMs !== null) && (
        <span className="ml-1.5 text-xs text-muted">
          {[time, entry.durationMs === null ? null : formatDuration(entry.durationMs)]
            .filter((part) => part !== null)
            .join(' · ')}
        </span>
      )}
    </div>
  );
}

/** Current time, refreshed every half minute while `enabled`, for relative times. */
function useNow(enabled: boolean): Date {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    if (!enabled) {
      return;
    }
    const timer = window.setInterval(() => setNow(new Date()), 30_000);
    return () => window.clearInterval(timer);
  }, [enabled]);
  return now;
}
