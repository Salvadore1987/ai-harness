import { Loader2 } from 'lucide-react';
import { useState } from 'react';
import type { ContextSectionKind } from '@shared/protocol';
import { barShares, sectionTokens, tokens } from '../../lib/context';
import { commands, useChat, useWorkspace } from '../../store';
import { AgentAutostartSwitch, KnowledgeSwitch, MemorySwitch } from '../SessionSwitch';
import { PanelButton, PanelCard, PanelRow } from './PanelCard';
import { RulesRows } from './RulesRows';

const numbers = new Intl.NumberFormat('ru-RU');

const COLORS: Readonly<Record<ContextSectionKind, string>> = {
  base: 'bg-subtle',
  skills: 'bg-context-skills',
  instructions: 'bg-accent',
  memory: 'bg-context-memory',
  knowledge: 'bg-context-knowledge',
  history: 'bg-context-history',
};

/**
 * «Контекст»: how full the budget is, then one row for each part the user can act on: its tokens
 * and its action. The system prompt and skills have no action and stay in the line under the bar.
 */
export function ContextSection({ inChat }: { inChat: boolean }) {
  const usage = useWorkspace((state) => state.contextUsage);
  const busy = useWorkspace((state) => state.busy);
  const turnRunning = useChat((state) => state.activeKey !== null);
  const [compacting, setCompacting] = useState(false);

  const percent = usage === null ? 0 : Math.min(100, Math.max(0, usage.percent));
  const sections = usage?.sections ?? [];
  const used = (kind: ContextSectionKind) => sectionTokens(sections, kind);
  const detail = (kind: ContextSectionKind) => (usage === null ? 'Нет данных' : tokens(used(kind)));
  const files = usage?.instructions ?? [];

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
    <section className="flex flex-col gap-4.5" aria-label="Контекст">
      <div className="px-0.5">
        <div className="flex flex-wrap items-baseline justify-between gap-x-2">
          <span
            className={`text-[26px] leading-8 font-semibold ${
              percent >= 90 ? 'text-danger' : percent >= 70 ? 'text-accent' : 'text-fg'
            }`}
          >
            {usage === null ? '—' : `${String(Math.round(percent))}\u00a0%`}
          </span>
          <span className="text-[13px] text-subtle">
            {usage === null
              ? 'Нет данных'
              : `${numbers.format(usage.usedTokens)} из ${numbers.format(usage.budgetTokens)} токенов`}
          </span>
        </div>
        <div
          role="meter"
          aria-label="Заполнение контекста"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={Math.round(percent)}
          className="mt-2.5 mb-2 flex h-2 gap-px overflow-hidden rounded-full bg-border-strong"
        >
          {barShares(sections, percent).map(({ kind, width }) => (
            <span
              key={kind}
              className={`min-w-1 ${COLORS[kind]}`}
              style={{ width: `${String(width)}%` }}
            />
          ))}
        </div>
        {used('base') > 0 && (
          <p className="text-xs text-muted">
            Системный промпт {numbers.format(used('base'))}
            {used('skills') > 0 && `, навыки ${numbers.format(used('skills'))}`}
          </p>
        )}
      </div>

      <PanelCard note="Старые сообщения заменит краткая сводка.">
        <PanelRow
          title={inChat ? 'История чата' : 'История сессии'}
          detail={detail('history')}
          color={COLORS.history}
        >
          <PanelButton
            primary={percent >= 70}
            disabled={compacting || busy || turnRunning}
            title={turnRunning ? 'Дождитесь конца хода' : 'Сжать историю, как /compact'}
            onClick={() => void compact()}
          >
            {compacting && <Loader2 size={14} aria-hidden="true" className="animate-spin" />}
            Сжать историю
          </PanelButton>
        </PanelRow>
      </PanelCard>

      <PanelCard
        note={
          inChat && files.length === 0
            ? undefined
            : inChat
              ? 'Правила: памятка для модели, лежит в файле INIT.md.'
              : 'Правила: памятка о проекте для модели, лежит в файле INIT.md.'
        }
      >
        {usage !== null && <RulesRows files={files} used={used('instructions')} inChat={inChat} />}
        <MemorySwitch detail={detail('memory')} color={COLORS.memory} />
        <KnowledgeSwitch detail={detail('knowledge')} color={COLORS.knowledge} />
      </PanelCard>

      {/* A chat has no agents to start. */}
      {!inChat && (
        <PanelCard>
          <AgentAutostartSwitch />
        </PanelCard>
      )}
    </section>
  );
}
