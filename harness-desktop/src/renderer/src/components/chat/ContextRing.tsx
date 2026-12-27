import type { ContextUsage } from '@shared/protocol';

const numbers = new Intl.NumberFormat('ru-RU');
const RADIUS = 7;
const CIRCUMFERENCE = 2 * Math.PI * RADIUS;

/** Ring of the context in use (`context.usage`); turns amber past 70% and red past 90%. */
export function ContextRing({ usage }: { usage: ContextUsage | null }) {
  const percent = usage === null ? 0 : Math.min(100, Math.max(0, usage.percent));
  const color =
    percent >= 90
      ? 'var(--color-danger)'
      : percent >= 70
        ? 'var(--color-accent)'
        : 'var(--color-subtle)';
  const text =
    usage === null
      ? 'Контекст: нет данных'
      : `Контекст: ${numbers.format(usage.usedTokens)} из ${numbers.format(usage.budgetTokens)} токенов (${String(Math.round(percent))}%)`;

  return (
    <span
      role="img"
      aria-label={text}
      title={text}
      className="grid size-7 flex-none place-items-center"
    >
      <svg width="18" height="18" viewBox="0 0 18 18" aria-hidden="true">
        <circle
          cx="9"
          cy="9"
          r={RADIUS}
          fill="none"
          stroke="var(--color-border-strong)"
          strokeWidth="2"
        />
        <circle
          cx="9"
          cy="9"
          r={RADIUS}
          fill="none"
          stroke={color}
          strokeWidth="2"
          strokeLinecap="round"
          strokeDasharray={CIRCUMFERENCE}
          strokeDashoffset={CIRCUMFERENCE * (1 - percent / 100)}
          transform="rotate(-90 9 9)"
        />
      </svg>
    </span>
  );
}
