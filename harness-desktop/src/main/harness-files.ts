import { mkdir, stat } from 'node:fs/promises';
import { join } from 'node:path';

/** Name of the rules file, global and in a project (`FileInstructionsAdapter.FILE_NAME`). */
export const RULES_FILE = 'INIT.md';

/**
 * Where the harness reads the rules: `<HARNESS_HOME>/INIT.md` for every session,
 * `<project>/INIT.md` for the sessions of a project.
 */
export function rulesFile(home: string, project: string | null): string {
  return join(project ?? home, RULES_FILE);
}

/**
 * Where the harness looks for skills: `<HARNESS_HOME>/skills` for every session,
 * `<project>/.harness/skills` for the sessions of a project.
 */
export function skillsFolder(home: string, project: string | null): string {
  return project === null ? join(home, 'skills') : join(project, '.harness', 'skills');
}

export interface HarnessFileDeps {
  /** `HARNESS_HOME` of the running harness. */
  home(): Promise<string>;
  /** Whether a folder is a project in the settings. */
  isProject(path: string): Promise<boolean>;
  /** Opens a file or folder in the system app; resolves to an error text, `''` on success. */
  openPath(path: string): Promise<string>;
}

/**
 * Opens an existing rules file in the default editor.
 *
 * @returns the file, or `null` when the project is unknown, the file is missing or cannot open
 */
export async function openRules(deps: HarnessFileDeps, target: unknown): Promise<string | null> {
  const project = await targetProject(deps, target);
  if (project === undefined) {
    return null;
  }
  const file = rulesFile(await deps.home(), project);
  if (!(await isFile(file))) {
    return null;
  }
  return (await deps.openPath(file)) === '' ? file : null;
}

/**
 * Opens the skills folder, creating it first when missing.
 *
 * @returns the folder, or `null` when the project is unknown or the folder cannot be made
 */
export async function openSkills(deps: HarnessFileDeps, target: unknown): Promise<string | null> {
  const project = await targetProject(deps, target);
  if (project === undefined) {
    return null;
  }
  const folder = skillsFolder(await deps.home(), project);
  try {
    await mkdir(folder, { recursive: true });
  } catch {
    return null;
  }
  return (await deps.openPath(folder)) === '' ? folder : null;
}

/** Project of a request from the renderer: `null` for the global files, `undefined` if refused. */
async function targetProject(
  deps: HarnessFileDeps,
  target: unknown,
): Promise<string | null | undefined> {
  if (typeof target !== 'object' || target === null) {
    return undefined;
  }
  const project = (target as Record<string, unknown>)['project'];
  if (project === null) {
    return null;
  }
  return typeof project === 'string' && (await deps.isProject(project)) ? project : undefined;
}

async function isFile(path: string): Promise<boolean> {
  try {
    return (await stat(path)).isFile();
  } catch {
    return false;
  }
}
