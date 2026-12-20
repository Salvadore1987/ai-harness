import type { ContextSection, ContextSectionKind } from '@shared/protocol';

const numbers = new Intl.NumberFormat('ru-RU');

const KINDS: Readonly<Record<ContextSectionKind, { label: string; color: string }>> = {
  base: { label: 'Системный промпт', color: 'bg-subtle' },
  instructions: { label: 'Правила', color: 'bg-accent' },
  skills: { label: 'Skills', color: 'bg-[#8fb7e8]' },
  memory: { label: 'Память', color: 'bg-[#9ccf8f]' },
  knowledge: { label: 'База знаний', color: 'bg-[#d9b36c]' },
  history: { label: 'История', color: 'bg-[#6f6f6f]' },
};

/** How the tokens of the next request split between the parts of the prompt. */
export function SectionsBreakdown({ sections }: { sections: readonly ContextSection[] }) {
  const total = sections.reduce((sum, section) => sum + section.tokens, 0);
  if (total === 0) {
    return null;
  }
  return (
    <div className="flex flex-col gap-1.5 px-1">
      <div className="flex h-1.5 overflow-hidden rounded-full bg-border-strong" aria-hidden="true">
        {sections.map((section) => (
          <div
            key={section.kind}
            className={KINDS[section.kind].color}
            style={{ width: `${String((section.tokens / total) * 100)}%` }}
          />
        ))}
      </div>
      <ul className="flex flex-col gap-0.5 text-[12px]" aria-label="Разделы контекста">
        {sections.map((section) => (
          <li key={section.kind} className="flex items-center gap-2">
            <span
              aria-hidden="true"
              className={`size-2 flex-none rounded-full ${KINDS[section.kind].color}`}
            />
            <span className="flex-1 text-subtle">{KINDS[section.kind].label}</span>
            <span className="text-fg-soft tabular-nums">{numbers.format(section.tokens)}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}
