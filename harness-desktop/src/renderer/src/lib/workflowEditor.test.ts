import { describe, expect, it } from 'vitest';
import type { WorkflowDefinition } from '@shared/protocol';
import {
  assignAgent,
  addNode,
  addOutcome,
  connect,
  disconnect,
  emptyWorkflow,
  formatWorkflow,
  freeWorkflowName,
  normalizeName,
  parseWorkflow,
  workflowNameError,
  nodeIdError,
  outcomeError,
  removeNode,
  removeOutcome,
  renameNode,
  renameOutcome,
  targetChoices,
  updateNode,
} from './workflowEditor';

const LOOP: WorkflowDefinition = {
  name: 'loop',
  start: 'plan',
  nodes: {
    plan: {
      type: 'agent',
      prompt: 'План: {{input}}, замечания {{ approve }}',
      outcomes: { done: ['approve'] },
    },
    approve: {
      type: 'decision',
      prompt: 'Утвердить? {{plan}}',
      outcomes: { approved: ['end'], rework: ['plan'] },
    },
  },
};

describe('workflow editor', () => {
  it('adds nodes below the others, numbers them by type and makes the first one start', () => {
    // Act
    const first = addNode(emptyWorkflow('flow'), 'agent');
    const second = addNode(first.definition, 'agent');
    const third = addNode(second.definition, 'join');

    // Assert
    expect([first.id, second.id, third.id]).toEqual(['agent-1', 'agent-2', 'join-1']);
    expect(third.definition.start).toBe('agent-1');
    expect(third.definition.nodes['agent-1']).toEqual({
      type: 'agent',
      prompt: '',
      outcomes: { done: [] },
      position: { x: 0, y: 0 },
    });
    expect(third.definition.nodes['agent-2']?.position).toEqual({ x: 0, y: 110 });
    expect(third.definition.nodes['join-1']).toEqual({
      type: 'join',
      outcomes: { done: [] },
      position: { x: 0, y: 220 },
    });
  });

  it('renames a node in its place, in the links, in start and in the templates', () => {
    // Act
    const renamed = renameNode(LOOP, 'approve', 'review');

    // Assert
    expect(Object.keys(renamed.nodes)).toEqual(['plan', 'review']);
    expect(renamed.nodes.plan?.outcomes).toEqual({ done: ['review'] });
    expect(renamed.nodes.plan?.prompt).toBe('План: {{input}}, замечания {{review}}');
    expect(renameNode(LOOP, 'plan', 'draft').start).toBe('draft');
    expect(renameNode(LOOP, 'plan', 'draft').nodes.review).toBeUndefined();
  });

  it('keeps onLimit on a renamed decision and drops it with a removed one', () => {
    // Arrange
    const limited = updateNode(LOOP, 'plan', { onLimit: 'approve' });

    // Act
    const renamed = renameNode(limited, 'approve', 'ask');
    const removed = removeNode(limited, 'approve');

    // Assert
    expect(renamed.nodes.plan?.onLimit).toBe('ask');
    expect(removed.nodes.plan).not.toHaveProperty('onLimit');
  });

  it('removes a node with the links to it and start', () => {
    // Act
    const removed = removeNode(LOOP, 'plan');

    // Assert
    expect(removed.start).toBeUndefined();
    expect(removed.nodes).toEqual({
      approve: {
        type: 'decision',
        prompt: 'Утвердить? {{plan}}',
        outcomes: { approved: ['end'], rework: [] },
      },
    });
  });

  it('links an outcome to several targets once and unlinks them', () => {
    // Act
    const linked = connect(
      connect(connect(LOOP, 'approve', 'approved', 'plan'), 'approve', 'approved', 'plan'),
      'x',
      'done',
      'plan',
    );
    const unlinked = disconnect(linked, 'approve', 'approved', 'end');

    // Assert
    expect(linked.nodes.approve?.outcomes?.approved).toEqual(['end', 'plan']);
    expect(unlinked.nodes.approve?.outcomes?.approved).toEqual(['plan']);
    expect(targetChoices(linked, 'approve', 'approved')).toEqual(['approve']);
  });

  it('adds, renames and removes outcomes keeping their order and targets', () => {
    // Act
    const added = addOutcome(LOOP, 'approve');
    const renamed = renameOutcome(added, 'approve', 'approved', 'yes');
    const removed = removeOutcome(renamed, 'approve', 'rework');

    // Assert
    expect(Object.keys(added.nodes.approve?.outcomes ?? {})).toEqual([
      'approved',
      'rework',
      'outcome-3',
    ]);
    expect(removed.nodes.approve?.outcomes).toEqual({ yes: ['end'], 'outcome-3': [] });
  });

  it('drops a field set to nothing instead of writing it empty', () => {
    // Act
    const node = updateNode(updateNode(LOOP, 'plan', { maxVisits: 5 }), 'plan', {
      maxVisits: undefined,
    }).nodes.plan;

    // Assert
    expect(node).not.toHaveProperty('maxVisits');
  });

  it('checks the names of nodes and outcomes', () => {
    // Act & Assert
    expect(nodeIdError(LOOP, 'code')).toBeNull();
    expect(nodeIdError(LOOP, 'plan', 'plan')).toBeNull();
    expect(nodeIdError(LOOP, 'plan')).toBe('такой узел уже есть');
    expect(nodeIdError(LOOP, 'end')).toBe('имя end занято');
    expect(nodeIdError(LOOP, 'Plan')).not.toBeNull();
    const approve = LOOP.nodes.approve;
    expect(approve === undefined ? null : outcomeError(approve, 'rework')).toBe(
      'такой исход уже есть',
    );
  });

  it('turns a typed name into a file name and says which characters do not fit', () => {
    // Act
    const typed = normalizeName('My Flow_one');

    // Assert
    expect(typed).toBe('my-flow-one');
    expect(workflowNameError(typed)).toBeNull();
    expect(workflowNameError('')).toBe('Введите имя workflow');
    expect(workflowNameError('план-1')).toContain('п л а н');
  });

  it('offers the first free workflow-N name', () => {
    // Act
    const name = freeWorkflowName(['workflow-1', 'workflow-3']);

    // Assert
    expect(name).toBe('workflow-2');
  });

  it('reads back the YAML it writes and refuses a node of an unknown type', () => {
    // Act
    const parsed = parseWorkflow(formatWorkflow(LOOP));
    const wrong = parseWorkflow('name: x\nnodes:\n  a: { type: robot }');
    const broken = parseWorkflow('name: [');

    // Assert
    expect(parsed).toEqual({ ok: true, definition: LOOP });
    expect(wrong).toEqual({
      ok: false,
      error: 'Узел a: type должен быть agent, decision или join',
    });
    expect(broken.ok).toBe(false);
  });
});

describe('assignAgent', () => {
  it('takes away what the agent brings itself, and keeps the rest of the node', () => {
    // Arrange
    const definition: WorkflowDefinition = {
      name: 'flow',
      nodes: {
        fix: {
          type: 'agent',
          provider: 'ollama',
          model: 'm',
          thinking: true,
          tools: ['grep'],
          prompt: 'Исправь',
          maxVisits: 2,
        },
      },
    };

    // Act
    const byAgent = assignAgent(definition, 'fix', 'coder');
    const byModel = assignAgent(byAgent, 'fix', undefined);

    // Assert
    expect(byAgent.nodes['fix']).toEqual({
      type: 'agent',
      agent: 'coder',
      prompt: 'Исправь',
      maxVisits: 2,
    });
    expect(byModel.nodes['fix']).toEqual({ type: 'agent', prompt: 'Исправь', maxVisits: 2 });
  });
});
