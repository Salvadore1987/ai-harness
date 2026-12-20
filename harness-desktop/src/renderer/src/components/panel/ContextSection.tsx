import { Loader2, Shrink } from 'lucide-react';
import { useState } from 'react';
import { commands, useChat, useWorkspace } from '../../store';
import { SectionTitle } from '../RightPanel';
import { KnowledgeSwitch, MemorySwitch } from '../SessionSwitch';
import { RulesList } from './RulesList';
import { SectionsBreakdown } from './SectionsBreakdown';

const numbers = new Intl.NumberFormat('ru-RU');

/**
 * «Контекст»: tokens in use against the budget and how they split, a manual compaction, the
 * rules files, the memory and knowledge base switches.
 */
export function ContextSection() {
  const usage = useWorkspace((state) => state.contextUsage);
  const busy = useWorkspace((state) => state.busy);
  const turnRunning = useChat((state) => state.activeKey !== null);
  const [compacting, setCompacting] = useState(false);

  const percent = usage === null ? 0 : Math.min(100, Math.max(0, usage.percent));
  const color = percent >= 90 ? 'bg-danger' : percent >= 70 ? 'bg-accent' : 'bg-subtle';

  const compact = async () => {
    setCompacting(true);
    try {
      // Same as /compact: the note or the error goes to the chat.
      await commands.run({ name: '/compact', argument: '' });
    } finally {
      setCompacting(false);
    }
  };

  return (
    <section className="flex flex-col gap-2" aria-labelledby="panel-context">
      <SectionTitle id="panel-context">Контекст</SectionTitle>
      <div
        role="meter"
        aria-label="Заполнение контекста"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(percent)}
        className="mx-1 h-1.5 overflow-hidden rounded-full bg-border-strong"
      >
        <div className={`h-full rounded-full ${color}`} style={{ width: `${String(percent)}%` }} />
      </div>
      <div className="flex justify-between px-1 text-[12px] text-subtle">
        <span>
          {usage === null
            ? 'Нет данных'
            : `${numbers.format(usage.usedTokens)} / ${numbers.format(usage.budgetTokens)} токенов`}
        </span>
        {usage !== null && <span>{Math.round(percent)}%</span>}
      </div>
      {usage !== null && <SectionsBreakdown sections={usage.sections} />}
      <button
        type="button"
        onClick={() => void compact()}
        disabled={compacting || busy || turnRunning}
        title={turnRunning ? 'Дождитесь конца хода' : 'Сжать историю сессии, как /compact'}
        className="mx-1 flex h-8 items-center gap-2 self-start rounded-lg border border-border-strong px-2.5 text-[12.5px] text-fg-soft hover:bg-active disabled:opacity-50 disabled:hover:bg-transparent"
      >
        {compacting ? (
          <Loader2 size={14} aria-hidden="true" className="animate-spin" />
        ) : (
          <Shrink size={14} aria-hidden="true" />
        )}
        Сжать историю
      </button>
      {usage !== null && <RulesList files={usage.instructions} />}
      <div className="mx-1 flex flex-col gap-1 pt-1">
        <MemorySwitch />
        <span className="text-[12px] text-muted">
          Факты из памяти в промпте, инструменты memory_save и memory_forget. Записи — в настройках.
        </span>
      </div>
      <div className="mx-1 flex flex-col gap-1 pt-1">
        <KnowledgeSwitch />
        <span className="text-[12px] text-muted">
          Поиск по проиндексированным документам, инструмент knowledge_search. Коллекции — в
          настройках.
        </span>
      </div>
    </section>
  );
}
