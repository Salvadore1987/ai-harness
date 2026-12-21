import { describe, expect, it } from 'vitest';
import type { WorkflowDefinition, WorkflowRunEvent } from '@shared/protocol';
import { graphEdges, graphNodes, launchSummary, layout, nodeFeed, runProgress } from './workflows';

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
    const summary = launchSummary(FEATURE);

    // Assert
    expect(summary).toEqual({
      providers: [
        { provider: 'anthropic', nodes: ['plan', 'bugs', 'review'] },
        { provider: 'ollama', nodes: ['code', 'style'] },
      ],
      writers: [{ node: 'code', tools: ['write_file', 'edit_file', 'run_command'] }],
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
    expect(progress).toEqual({ stages: ['approve'], percent: 50 });
  });

  it('is 100% for a completed run', () => {
    // Act
    const progress = runProgress({ status: 'completed', definition, active: [], nodes: {} });

    // Assert
    expect(progress).toEqual({ stages: [], percent: 100 });
  });
});
