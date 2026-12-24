import { describe, expect, it } from 'vitest';
import { createStore } from 'zustand/vanilla';
import type { HarnessApi, HarnessFailure } from '@shared/api';
import type { SessionState, SkillSummary } from '@shared/protocol';
import { createSkillsStore } from './skills';
import type { WorkspaceStore } from './workspace';

function session(cwd: string): SessionState {
  return {
    sessionId: 's1',
    title: null,
    cwd,
    provider: 'ollama',
    model: 'qwen3.5:27b',
    mode: 'manual',
    thinkingEnabled: false,
    thinkingSupported: true,
    toolsSupported: true,
    memoryEnabled: true,
    knowledgeEnabled: true,
    agentAutostart: false,
  };
}

function skill(name: string, source: SkillSummary['source']): SkillSummary {
  return { name, description: `Skill ${name}`, source, path: `/skills/${name}` };
}

const GLOBAL = skill('commit-message', 'global');
const REVIEW = skill('review', 'project');

/** Harness double: the skills each folder sees; records the folders listed. */
class Fixture {
  readonly listed: string[] = [];
  readonly byFolder = new Map<string, SkillSummary[]>([
    ['/work/app', [GLOBAL, REVIEW]],
    ['/home/.harness/chats', [GLOBAL]],
  ]);
  failure: HarnessFailure | null = null;
  readonly workspace = createStore<{ session: SessionState | null; connected: boolean }>()(() => ({
    session: session('/work/app'),
    connected: true,
  }));

  readonly api = {
    skills: {
      list: ({ cwd }: { cwd?: string }) => {
        this.listed.push(cwd ?? '*');
        if (this.failure !== null) {
          // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- preload rejects with plain HarnessFailure objects
          return Promise.reject(this.failure);
        }
        return Promise.resolve({ skills: this.byFolder.get(cwd ?? '') ?? [] });
      },
    },
  };

  store() {
    return createSkillsStore(
      this.api as unknown as HarnessApi,
      this.workspace as unknown as WorkspaceStore,
    );
  }
}

const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

describe('skills store', () => {
  it('lists the skills of the open session at once', async () => {
    // Arrange
    const fixture = new Fixture();

    // Act
    const store = fixture.store();
    await flush();

    // Assert
    expect(fixture.listed).toEqual(['/work/app']);
    expect(store.getState()).toMatchObject({ skills: [GLOBAL, REVIEW], cwd: '/work/app' });
  });

  it('follows the session folder and lists again after a reconnect', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    await flush();

    // Act
    fixture.workspace.setState({ session: session('/home/.harness/chats') });
    await flush();
    fixture.workspace.setState({ connected: false });
    fixture.workspace.setState({ connected: true });
    await flush();

    // Assert
    expect(fixture.listed).toEqual(['/work/app', '/home/.harness/chats', '/home/.harness/chats']);
    expect(store.getState().skills).toEqual([GLOBAL]);
  });

  it('empties the list without a session and keeps the error of a failed list', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    await flush();
    fixture.failure = { code: 999999, message: 'Сбой', harnessCode: '999999' };

    // Act
    await store.getState().refresh();
    const failed = store.getState();
    fixture.workspace.setState({ session: null });
    await flush();

    // Assert
    expect(failed).toMatchObject({ skills: [], error: 'Сбой' });
    expect(store.getState()).toMatchObject({ skills: [], cwd: null, error: null });
  });

  it('drops a list that comes back after the session moved to another folder', async () => {
    // Arrange
    const fixture = new Fixture();
    const store = fixture.store();
    await flush();
    fixture.byFolder.set('/work/app', [REVIEW]);

    // Act
    const pending = store.getState().refresh();
    fixture.workspace.setState({ session: session('/home/.harness/chats') });
    await pending;
    await flush();

    // Assert
    expect(store.getState()).toMatchObject({ skills: [GLOBAL], cwd: '/home/.harness/chats' });
  });
});
