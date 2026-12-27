import type { InstructionFile } from '@shared/protocol';
import { tokens } from '../../lib/context';
import { chat, commands, useChat, useWorkspace } from '../../store';
import { PanelButton, PanelRow } from './PanelCard';

const numbers = new Intl.NumberFormat('ru-RU');

const TITLES: Readonly<Record<InstructionFile['scope'], string>> = {
  global: 'Общие правила',
  project: 'Правила проекта',
};

interface RulesRowsProps {
  files: readonly InstructionFile[];
  /** Tokens of all the rules together. */
  used: number;
  inChat: boolean;
}

/**
 * The `INIT.md` files in the prompt of the session, each with «Открыть файл» in the default
 * editor. A project without its own file offers `/init`.
 */
export function RulesRows({ files, used, inChat }: RulesRowsProps) {
  const cwd = useWorkspace((state) => state.session?.cwd ?? null);
  const busy = useWorkspace((state) => state.busy);
  const turnRunning = useChat((state) => state.activeKey !== null);
  const hasProjectRules = files.some((file) => file.scope === 'project');

  const open = async (file: InstructionFile) => {
    const project = file.scope === 'project' ? cwd : null;
    const opened = await window.harness.harnessFiles.openRules({ project });
    if (opened === null) {
      chat.getState().notify({ tone: 'error', text: `Не удалось открыть ${file.path}` });
    }
  };

  return (
    <>
      {files.map((file) => (
        <PanelRow
          key={file.path}
          title={TITLES[file.scope]}
          color="bg-accent"
          detail={
            <>
              {/* The harness counts the tokens of the rules together, not by file. */}
              {files.length === 1 ? tokens(used) : `${numbers.format(file.chars)} симв.`}
              {file.truncated && <span className="text-accent"> · обрезан по лимиту</span>}
            </>
          }
        >
          <PanelButton
            label={`Открыть файл ${file.path}`}
            title={`Открыть ${file.path}`}
            onClick={() => void open(file)}
          >
            Открыть файл
          </PanelButton>
        </PanelRow>
      ))}
      {cwd !== null && !inChat && !hasProjectRules && (
        <PanelRow title={TITLES.project} color="bg-accent" detail="Ещё не созданы">
          <PanelButton
            disabled={busy || turnRunning}
            title={
              turnRunning
                ? 'Дождитесь конца хода'
                : 'Модель изучит проект и запишет INIT.md, как /init'
            }
            onClick={() => void commands.initProject(cwd)}
          >
            Создать правила
          </PanelButton>
        </PanelRow>
      )}
    </>
  );
}
