import { describe, expect, it } from 'vitest';
import type { WorkflowDefinition, WorkflowRunEvent } from '@shared/protocol';
import {
  failureExplanation,
  graphEdges,
  graphNodes,
  launchSummary,
  layout,
  nodeFeed,
  runFailures,
  resumeText,
  runProgress,
  stagesText,
  sidebarWorkflows,
  times,
} from './workflows';

/** The example of spec.md: plan, approval, code, two reviews in parallel, a review loop. */
const FEATURE: WorkflowDefinition = {
  name: 'feature',
  start: 'plan',
  nodes: {
    plan: {
      type: 'agent',
      provider: 'anthropic',
      model: 'claude-opus-5-5',
      tools: ['read_file', 'grep'],
      outcomes: { done: ['approve'] },
    },
    approve: { type: 'decision', outcomes: { approved: ['code'], rework: ['plan'] } },
    code: {
      type: 'agent',
      provider: 'ollama',
      model: 'qwen3.5:27b',
      tools: ['read_file', 'write_file', 'edit_file', 'run_command'],
      outcomes: { done: ['bugs', 'style'] },
    },
    bugs: { type: 'agent', provider: 'anthropic', outcomes: { done: ['reviews'] } },
    style: { type: 'agent', provider: 'ollama', outcomes: { done: ['reviews'] } },
    reviews: { type: 'join', outcomes: { done: ['review'] } },
    review: {
      type: 'agent',
      provider: 'anthropic',
      outcomes: { approved: ['end'], changes_requested: ['code'] },
    },
  },
};

describe('workflow graph', () => {
  it('lays the nodes out in layers from start, branches side by side, end last', () => {
    // Act
    const points = layout(FEATURE);

    // Assert
    expect(graphNodes(FEATURE)).toEqual([...Object.keys(FEATURE.nodes), 'end']);
    expect(points).toEqual({
      plan: { x: 0, y: 0 },
      approve: { x: 0, y: 110 },
      code: { x: 0, y: 220 },
      bugs: { x: -130, y: 330 },
      style: { x: 130, y: 330 },
      reviews: { x: 0, y: 440 },
      review: { x: 0, y: 550 },
      end: { x: 0, y: 660 },
    });
  });

  it('keeps a stored position and puts unreachable nodes after the reachable ones', () => {
    // Arrange
    const definition: WorkflowDefinition = {
      name: 'small',
      start: 'a',
      nodes: {
        a: { type: 'agent', position: { x: 5, y: 7 }, outcomes: { done: ['end'] } },
        lost: { type: 'agent', outcomes: { done: ['a'] } },
      },
    };

    // Act
    const points = layout(definition);

    // Assert
    expect(points).toEqual({ a: { x: 5, y: 7 }, lost: { x: 0, y: 110 }, end: { x: 0, y: 220 } });
  });

  it('marks the lines back to earlier layers and names outcomes only where there are several', () => {
    // Act
    const edges = graphEdges(FEATURE);

    // Assert
    expect(edges.filter((edge) => edge.back).map((edge) => edge.id)).toEqual([
      'approve:rework:plan',
      'review:changes_requested:code',
    ]);
    expect(edges.find((edge) => edge.id === 'plan:done:approve')?.label).toBeNull();
    expect(edges.find((edge) => edge.id === 'review:approved:end')?.label).toBe('approved');
  });
});

describe('launchSummary', () => {
  it('groups the agents by provider and lists the nodes that write or run commands', () => {
    // Act
    const summary = launchSummary(FEATURE, {});

    // Assert
    expect(summary).toEqual({
      providers: [
        { provider: 'anthropic', nodes: ['plan', 'bugs', 'review'] },
        { provider: 'ollama', nodes: ['code', 'style'] },
      ],
      writers: [{ node: 'code', tools: ['write_file', 'edit_file', 'run_command'] }],
    });
  });

  it('names the agents, takes their providers and counts all but a planning one as writers', () => {
    // Arrange
    const agent = (name: string, provider: string) => ({
      name,
      provider,
      description: '',
      model: 'm',
      thinking: false,
      skills: [],
      systemPrompt: '',
      extra: {},
    });
    const node = (name: string) => ({ type: 'agent' as const, agent: name });

    // Act
    const summary = launchSummary(
      { name: 'flow', nodes: { look: node('reader'), fix: node('coder'), lost: node('gone') } },
      {
        reader: { ...agent('reader', 'ollama'), permissionMode: 'plan' },
        coder: agent('coder', 'anthropic'),
      },
    );

    // Assert
    expect(summary).toEqual({
      providers: [
        { provider: 'ollama', nodes: ['look (агент reader)'] },
        { provider: 'anthropic', nodes: ['fix (агент coder)'] },
        { provider: 'агент не найден', nodes: ['lost (агент gone)'] },
      ],
      writers: [
        { node: 'fix (агент coder)', tools: [] },
        { node: 'lost (агент gone)', tools: [] },
      ],
    });
  });
});

describe('nodeFeed', () => {
  it('joins the fragments of one node and attaches tool results to their calls', () => {
    // Arrange
    const event = (nodeId: string, rest: Partial<WorkflowRunEvent>): WorkflowRunEvent => ({
      runId: 'r1',
      nodeId,
      visit: 1,
      kind: 'content',
      ...rest,
    });
    const events = [
      event('bugs', { kind: 'thinking', text: 'Смотрю ' }),
      event('style', { text: 'чужой текст' }),
      event('bugs', { kind: 'thinking', text: 'код' }),
      event('bugs', {
        kind: 'toolCall',
        toolCall: { callId: 'c1', name: 'grep', arguments: '{"pattern":"x"}' },
      }),
      event('bugs', {
        kind: 'toolResult',
        toolResult: {
          callId: 'c1',
          name: 'grep',
          ok: true,
          output: 'a.java',
          truncated: false,
          durationMs: 3,
        },
      }),
      event('bugs', { text: 'Ошибок ' }),
      event('bugs', { text: 'нет' }),
    ];

    // Act
    const blocks = nodeFeed(events, 'bugs');

    // Assert
    expect(blocks).toEqual([
      { type: 'thinking', text: 'Смотрю код' },
      {
        type: 'tool',
        callId: 'c1',
        name: 'grep',
        arguments: '{"pattern":"x"}',
        result: { ok: true, output: 'a.java', truncated: false, durationMs: 3, diff: null },
      },
      { type: 'text', text: 'Ошибок нет' },
    ]);
  });
});

describe('nodeFeed with agents', () => {
  it('puts the work and the wait of a called agent into the card of its call', () => {
    // Arrange
    const base = { runId: 'r1', nodeId: 'fix', visit: 1 };
    const events: WorkflowRunEvent[] = [
      {
        ...base,
        kind: 'toolCall',
        toolCall: { callId: 'a1', name: 'agent_run', arguments: '{}' },
      },
      { ...base, kind: 'content', text: 'смотрю', subagentId: 'a1', agent: 'reader' },
      { ...base, kind: 'agentWaiting', writer: 'coder', subagentId: 'a1', agent: 'reader' },
      { ...base, kind: 'content', text: 'Жду' },
    ];

    // Act
    const blocks = nodeFeed(events, 'fix');

    // Assert
    expect(blocks).toMatchObject([
      {
        callId: 'a1',
        result: null,
        agent: { blocks: [{ type: 'text', text: 'смотрю' }], writer: 'coder' },
      },
      { type: 'text', text: 'Жду' },
    ]);
  });
});

describe('texts of a run', () => {
  it('declines the number of stages', () => {
    // Act
    const texts = [stagesText(1, 2), stagesText(0, 1), stagesText(3, 21)];

    // Assert
    expect(texts).toEqual(['1 из 2 этапов', '0 из 1 этапа', '3 из 21 этапа']);
  });

  it('names the node a run continues from with the right preposition', () => {
    // Act
    const texts = ['spec', 'review', 'security', 'сборка', 'схема', undefined].map(resumeText);

    // Assert
    expect(texts).toEqual([
      'Продолжить со spec',
      'Продолжить с review',
      'Продолжить с security',
      'Продолжить со сборка',
      'Продолжить со схема',
      'Продолжить',
    ]);
  });
});

describe('runProgress', () => {
  const definition: WorkflowDefinition = {
    name: 'flow',
    start: 'spec',
    nodes: {
      spec: { type: 'agent', outcomes: { done: ['review'] } },
      review: { type: 'agent', outcomes: { valid: ['approve'], invalid: ['spec'] } },
      approve: { type: 'decision', outcomes: { approved: ['end'] } },
      plan: { type: 'agent', outcomes: { done: ['end'] } },
    },
  };

  it('names the active nodes and counts the completed ones', () => {
    // Act
    const progress = runProgress({
      status: 'waiting',
      definition,
      active: ['approve'],
      nodes: {
        spec: { status: 'completed', visits: 1 },
        review: { status: 'completed', visits: 1 },
        approve: { status: 'waiting', visits: 1 },
      },
    });

    // Assert
    expect(progress).toEqual({ stages: ['approve'], done: 2, total: 4 });
  });

  it('counts every node of a completed run as done', () => {
    // Act
    const progress = runProgress({ status: 'completed', definition, active: [], nodes: {} });

    // Assert
    expect(progress).toEqual({ stages: [], done: 4, total: 4 });
  });
});

describe('failureExplanation', () => {
  const definition: WorkflowDefinition = {
    name: 'flow',
    start: 'spec',
    nodes: {
      spec: { type: 'agent', outcomes: { done: ['review'] } },
      review: { type: 'agent', outcomes: { valid: ['approve'], invalid: ['spec'] } },
      approve: { type: 'decision', outcomes: { approved: ['end'], rework: ['spec'] } },
    },
  };

  it('names the node that kept sending a node back until it ran out of visits', () => {
    // Act
    const explanation = failureExplanation(
      {
        definition,
        nodes: {
          spec: {
            status: 'failed',
            visits: 3,
            failure: { reason: 'visit_limit', message: 'The node may be visited 3 times' },
          },
          review: { status: 'completed', visits: 3, outcome: 'invalid', answer: ' Нет REST API ' },
        },
      },
      'spec',
    );

    // Assert
    expect(explanation).toMatchObject({
      title: 'Узел исчерпал лимит посещений',
      visits: { done: 3, limit: 3 },
      loop: { node: 'review', outcome: 'invalid', answer: 'Нет REST API' },
    });
  });

  it('puts an unknown reason in general words and gives nothing for a healthy node', () => {
    // Act
    const failed = failureExplanation(
      {
        definition,
        nodes: {
          spec: { status: 'failed', visits: 1, failure: { reason: 'error', message: '500' } },
        },
      },
      'spec',
    );
    const healthy = failureExplanation(
      { definition, nodes: { spec: { status: 'completed', visits: 1 } } },
      'spec',
    );

    // Assert
    expect(failed).toEqual({
      title: 'Ошибка модели или инструмента',
      hint: 'Причина в подробностях. Исправьте её и продолжите запуск.',
    });
    expect(healthy).toBeNull();
  });
});

describe('times', () => {
  it('agrees the word with the number', () => {
    // Act
    const words = [1, 2, 5, 11, 21, 22].map(times);

    // Assert
    expect(words).toEqual(['1 раз', '2 раза', '5 раз', '11 раз', '21 раз', '22 раза']);
  });
});

describe('runFailures', () => {
  const limit = { reason: 'visit_limit', message: 'The node may be visited 1 times' };

  it('keeps the failures a resume passed, the newest first, and marks the one in force', () => {
    // Act
    const failures = runFailures(
      { nodes: { spec: { status: 'failed', visits: 2, failure: limit } } },
      [
        { runId: 'r', nodeId: 'spec', visit: 1, kind: 'failure', failure: limit },
        { runId: 'r', nodeId: 'spec', visit: 2, kind: 'content', text: 'x' },
        { runId: 'r', nodeId: 'spec', visit: 2, kind: 'failure', failure: limit },
      ],
    );

    // Assert
    expect(failures.map(({ visit, current }) => ({ visit, current }))).toEqual([
      { visit: 2, current: true },
      { visit: 1, current: false },
    ]);
  });

  it('takes the failure of a run older than failures in the feed from the node', () => {
    // Act
    const failures = runFailures(
      { nodes: { spec: { status: 'failed', visits: 3, failure: limit } } },
      [],
    );

    // Assert
    expect(failures).toEqual([{ nodeId: 'spec', visit: 3, ...limit, current: true }]);
  });
});

describe('sidebarWorkflows', () => {
  const summary = (name: string) => ({ name, scope: 'project' as const, problems: 0 });
  const run = (workflowName: string, cwd = '/app') => ({ workflowName, cwd });

  it('puts workflows with working runs first and keeps runs of other folders apart', () => {
    // Arrange
    const workflows = ['a', 'b', 'c'].map(summary);
    const own = run('c');
    const elsewhere = run('a', '/other');

    // Act
    const list = sidebarWorkflows(workflows, [elsewhere, own], '/app');

    // Assert
    expect(list.shown.map((row) => row.workflow.name)).toEqual(['c', 'a', 'b']);
    expect(list.shown[0]?.runs).toEqual([own]);
    expect(list.others).toEqual([elsewhere]);
    expect(list.hidden).toBe(0);
  });

  it('counts the workflows past the limit and hands their runs to the others', () => {
    // Arrange
    const workflows = ['a', 'b', 'c'].map(summary);
    const runs = [run('a'), run('b')];

    // Act
    const list = sidebarWorkflows(workflows, runs, '/app', 1);

    // Assert
    expect(list.shown.map((row) => row.workflow.name)).toEqual(['a']);
    expect(list.hidden).toBe(2);
    expect(list.others).toEqual([runs[1]]);
  });
});
