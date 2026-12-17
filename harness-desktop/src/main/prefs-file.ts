import { mkdir, readFile, rename, writeFile } from 'node:fs/promises';
import { dirname } from 'node:path';
import { normalizePrefs, type Prefs } from '../shared/prefs';

/**
 * Settings file in `userData`. Writes go to a temporary file that replaces the old one, so a crash
 * mid-write never leaves broken JSON; writes are queued, so the last one wins.
 */
export class PrefsFile {
  private queue: Promise<void> = Promise.resolve();

  constructor(private readonly path: string) {}

  async load(): Promise<Prefs> {
    try {
      return normalizePrefs(JSON.parse(await readFile(this.path, 'utf-8')));
    } catch {
      return normalizePrefs(undefined);
    }
  }

  save(prefs: unknown): Promise<void> {
    const content = `${JSON.stringify(normalizePrefs(prefs), null, 2)}\n`;
    const write = async () => {
      await mkdir(dirname(this.path), { recursive: true });
      const temporary = `${this.path}.tmp`;
      await writeFile(temporary, content, 'utf-8');
      await rename(temporary, this.path);
    };
    this.queue = this.queue.then(write, write);
    return this.queue;
  }
}
