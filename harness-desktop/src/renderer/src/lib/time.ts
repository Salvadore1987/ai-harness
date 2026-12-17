const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

const shortDate = new Intl.DateTimeFormat('ru-RU', { day: 'numeric', month: 'short' });
const fullDate = new Intl.DateTimeFormat('ru-RU', {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
});

/** Short relative time for lists: «только что», «5 мин назад», «вчера», «3 дек.». */
export function relativeTime(iso: string, now: Date = new Date()): string {
  const time = new Date(iso);
  if (Number.isNaN(time.getTime())) {
    return '';
  }
  const elapsed = now.getTime() - time.getTime();
  if (elapsed < MINUTE) {
    return 'только что';
  }
  if (elapsed < HOUR) {
    return `${Math.floor(elapsed / MINUTE)} мин назад`;
  }
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  if (time.getTime() >= startOfToday) {
    return `${Math.floor(elapsed / HOUR)} ч назад`;
  }
  if (time.getTime() >= startOfToday - DAY) {
    return 'вчера';
  }
  return time.getFullYear() === now.getFullYear() ? shortDate.format(time) : fullDate.format(time);
}
