import { AlertTriangle, ExternalLink, FileText } from 'lucide-react';
import type { InstructionFile } from '@shared/protocol';
import { chat, commands, useChat, useWorkspace } from '../../store';
import { isChatSession } from '../../store/workspace';

const numbers = new Intl.NumberFormat('ru-RU');

const SCOPE_LABEL: Readonly<Record<InstructionFile['scope'], string>> = {
  global: 'Общие',
  project: 'Проект',
};

/**
 * The `INIT.md` files in the prompt of the session: scope, size, whether the limit cut them,
 * and «Открыть» in the default editor. A project without its own file offers `/init`.
 */
export function RulesList({ files }: { files: readonly InstructionFile[] }) {
  const session = useWorkspace((state) => state.session);
  const inChat = useWorkspace(isChatSession);
  const busy = useWorkspace((state) => state.busy);
  const turnRunning = useChat((state) => state.activeKey !== null);
  const hasProjectRules = files.some((file) => file.scope === 'project');

  const open = async (file: InstructionFile) => {
    const project = file.scope === 'project' ? (session?.cwd ?? null) : null;
    const opened = await window.harness.harnessFiles.openRules({ project });
    if (opened === null) {
      chat.getState().notify({ tone: 'error', text: `Не удалось открыть ${file.path}` });
    }
  };

  return (
    <div className="flex flex-col gap-1">
      <span className="px-1 text-[12px] text-subtle">Правила (INIT.md)</span>
      {files.length === 0 && <span className="px-1 text-[12px] text-muted">Файлов правил нет</span>}
      <ul className="flex flex-col gap-0.5" aria-label="Файлы правил">
        {files.map((file) => (
          <li
            key={file.path}
            className="flex items-center gap-2 rounded-lg px-1 py-1 text-[12.5px] hover:bg-hover"
          >
            <FileText size={14} aria-hidden="true" className="flex-none text-muted" />
            <span className="min-w-0 flex-1" title={file.path}>
              <span className="text-fg-soft">{SCOPE_LABEL[file.scope]}</span>
              <span className="text-muted"> · {numbers.format(file.chars)} симв.</span>
              {file.truncated && (
                <span className="flex items-center gap-1 text-accent">
                  <AlertTriangle size={12} aria-hidden="true" />
                  обрезан по лимиту
                </span>
              )}
            </span>
            <button
              type="button"
              aria-label={`Открыть ${file.path}`}
              title={`Открыть ${file.path}`}
              onClick={() => void open(file)}
              className="grid size-6 flex-none place-items-center rounded-md text-muted hover:bg-active hover:text-fg"
            >
              <ExternalLink size={13} aria-hidden="true" />
            </button>
          </li>
        ))}
      </ul>
      {session !== null && !inChat && !hasProjectRules && (
        <button
          type="button"
          disabled={busy || turnRunning}
          title="Модель изучит проект и запишет INIT.md, как /init"
          onClick={() => void commands.initProject(session.cwd)}
          className="mx-1 flex h-8 items-center gap-2 self-start rounded-lg border border-border-strong px-2.5 text-[12.5px] text-fg-soft hover:bg-active disabled:opacity-50 disabled:hover:bg-transparent"
        >
          <FileText size={14} aria-hidden="true" />
          Создать INIT.md
        </button>
      )}
    </div>
  );
}
