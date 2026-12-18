import { FolderOpen, RefreshCw, Sparkles } from 'lucide-react';
import { useEffect, useState } from 'react';
import type { SkillSummary } from '@shared/protocol';
import { skills, useSkills, useWorkspace } from '../../store';
import { isChatSession } from '../../store/workspace';

const SOURCE_LABEL: Readonly<Record<SkillSummary['source'], string>> = {
  global: 'общий',
  project: 'проект',
};

/**
 * «Skills» of the settings: the skills the current session sees and the folders they come from.
 * The harness scans the folders on every turn, so a new skill needs no restart.
 */
export function SkillsSettings() {
  const list = useSkills((state) => state.skills);
  const error = useSkills((state) => state.error);
  const connected = useWorkspace((state) => state.connected);
  const project = useWorkspace((state) =>
    state.session === null || isChatSession(state) ? null : state.session.cwd,
  );
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    if (connected) {
      void skills.getState().refresh();
    }
  }, [connected]);

  const openFolder = async (target: string | null) => {
    const opened = await window.harness.harnessFiles.openSkills({ project: target });
    setProblem(opened === null ? 'Не удалось открыть папку skills' : null);
  };

  const button =
    'flex h-8 items-center gap-2 rounded-lg border border-border-strong px-2.5 text-[12.5px] text-fg-soft hover:bg-active';

  return (
    <div className="flex flex-col gap-4">
      <p className="text-[12.5px] text-subtle">
        Skill — папка с <span className="font-mono">SKILL.md</span>: в начале файла{' '}
        <span className="font-mono">name</span> и <span className="font-mono">description</span>,
        дальше инструкции. Модель видит список и загружает нужный skill сама; вызвать его можно
        командой <span className="font-mono">/имя</span>. Skill проекта заменяет общий с тем же
        именем. Skills из чужих репозиториев — инструкции для модели: читайте их перед работой.
      </p>

      <div className="flex flex-wrap gap-2">
        <button type="button" className={button} onClick={() => void openFolder(null)}>
          <FolderOpen size={14} aria-hidden="true" />
          Общие skills
        </button>
        {project !== null && (
          <button type="button" className={button} onClick={() => void openFolder(project)}>
            <FolderOpen size={14} aria-hidden="true" />
            Skills проекта
          </button>
        )}
        <button
          type="button"
          aria-label="Обновить список skills"
          title="Обновить список"
          disabled={!connected}
          className={`${button} disabled:opacity-50`}
          onClick={() => void skills.getState().refresh()}
        >
          <RefreshCw size={14} aria-hidden="true" />
        </button>
      </div>

      {(problem ?? error) !== null && (
        <p role="alert" className="text-[12.5px] text-danger">
          {problem ?? error}
        </p>
      )}

      <section aria-label="Skills сессии" className="flex flex-col gap-1">
        <span className="text-xs text-subtle">
          {project === null ? 'Skills чата (только общие)' : 'Skills сессии проекта'}
        </span>
        {list.length === 0 ? (
          <p className="rounded-lg bg-[#1b1b1b] px-3 py-2.5 text-[12.5px] text-muted">
            Skills не найдены. Создайте папку с SKILL.md в{' '}
            <span className="font-mono">~/.harness/skills</span>
            {project !== null && (
              <>
                {' '}
                или <span className="font-mono">.harness/skills</span> проекта
              </>
            )}
            .
          </p>
        ) : (
          <ul className="flex flex-col gap-1">
            {list.map((skill) => (
              <li
                key={skill.name}
                className="flex items-start gap-2.5 rounded-lg bg-[#1b1b1b] px-3 py-2"
              >
                <Sparkles size={14} aria-hidden="true" className="mt-0.5 flex-none text-accent" />
                <span className="flex min-w-0 flex-1 flex-col gap-0.5">
                  <span className="flex items-center gap-2">
                    <span className="font-mono text-[13px] text-fg">/{skill.name}</span>
                    <span className="rounded border border-border-strong px-1.5 text-[11px] text-muted">
                      {SOURCE_LABEL[skill.source]}
                    </span>
                  </span>
                  <span className="text-[12.5px] text-fg-soft">{skill.description}</span>
                  <span className="truncate font-mono text-[11.5px] text-muted" title={skill.path}>
                    {skill.path}
                  </span>
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
