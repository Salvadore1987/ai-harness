import type { ApprovalReason, ApprovalRequest } from '@shared/protocol';
import { agentCall, formatArguments, parseArguments, toolLabel } from './tools';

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
export function approvalTitle({ name, reason, arguments: json }: ApprovalRequest): {
  title: string;
  warning: string;
} {
  const agent = reason === 'agent_run' ? agentCall(json).agent : '';
  return {
    title:
      reason === 'plan'
        ? 'Выполнить план?'
        : agent !== ''
          ? `Запустить агента «${visible(agent)}»?`
          : `Разрешить «${visible(toolLabel(name))}»?`,
    warning: WARNINGS[reason],
  };
}

/** Everything the user consents to, never shortened: the plan, the command or the arguments. */
export function approvalDetails({ name, arguments: json, reason, diff }: ApprovalRequest): string {
  const parsed = parseArguments(json) ?? {};
  if (reason === 'agent_create' && diff !== undefined) {
    // The arguments describe the agent, the diff below has the complete file.
    const { scope } = parsed;
    const global = typeof scope === 'string' && scope.trim().toLowerCase() === 'global';
    return visible(
      `${newAgentFile(diff).path}\nОбласть: ${global ? 'все проекты' : 'этот проект'}`,
    );
  }
  const { task } = agentCall(json);
  if (reason === 'agent_run' && task !== '' && Object.keys(parsed).length === 2) {
    return visible(task);
  }
  const only = reason === 'plan' ? 'plan' : name === 'run_command' ? 'command' : '';
  const value = parsed[diff === undefined ? only : 'path'];
  const complete = diff !== undefined || Object.keys(parsed).length === 1;
  return visible(typeof value === 'string' && complete ? value : formatArguments(json));
}

/** The diff to show under the details: that of a new agent without the path they already have. */
export function approvalDiff({ reason, diff }: ApprovalRequest): string | undefined {
  return reason === 'agent_create' && diff !== undefined ? newAgentFile(diff).text : diff;
}

/** The diff of a new agent starts with `+++ <path>`. */
function newAgentFile(diff: string): { path: string; text: string } {
  const [first = '', ...rest] = diff.split('\n');
  return { path: first.replace(/^\+\+\+ /, ''), text: rest.join('\n') };
}

/** The text comes from the model: control and direction characters could hide a part of it. */
export function visible(text: string): string {
  return text.replace(/(?![\n\t])[\p{Cc}\p{Cf}]/gu, '\uFFFD');
}
