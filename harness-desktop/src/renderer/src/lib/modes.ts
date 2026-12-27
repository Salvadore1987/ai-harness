import type { Mode } from '@shared/protocol';

/** Names of the permission modes in the UI; `/mode` and the files keep the harness names. */
export const MODE_LABEL: Readonly<Record<Mode, string>> = {
  chat: 'Чат',
  plan: 'Сначала план',
  manual: 'Вручную',
  'accept-edits': 'Правки без вопроса',
  auto: 'Всё без вопроса',
};
