import type { ApprovalReason, ApprovalRequest } from '@shared/protocol';
import { formatArguments, parseArguments, toolLabel } from './tools';

const WARNINGS: Readonly<Record<ApprovalReason, string>> = {
  mode: '',
  outside_project: 'Файл вне папки проекта',
  permission_settings: 'Это настройки разрешений проекта',
  dangerous_command: 'Опасная команда',
  agent_run: '',
  agent_create: '',
  plan: '',
};

/** What the question is about and why it deserves attention; `''` — nothing special. */
export function approvalTitle({ name, reason }: ApprovalRequest): {
  title: string;
  warning: string;
} {
  return {
    title: reason === 'plan' ? 'Выполнить план?' : `Разрешить «${visible(toolLabel(name))}»?`,
    warning: WARNINGS[reason],
  };
}

/** Everything the user consents to, never shortened: the plan, the command or the arguments. */
export function approvalDetails({ name, arguments: json, reason, diff }: ApprovalRequest): string {
  const parsed = parseArguments(json) ?? {};
  const only = reason === 'plan' ? 'plan' : name === 'run_command' ? 'command' : '';
  const value = parsed[diff === undefined ? only : 'path'];
  const complete = diff !== undefined || Object.keys(parsed).length === 1;
  return visible(typeof value === 'string' && complete ? value : formatArguments(json));
}

/** The text comes from the model: control and direction characters could hide a part of it. */
export function visible(text: string): string {
  return text.replace(/(?![\n\t])[\p{Cc}\p{Cf}]/gu, '\uFFFD');
}
