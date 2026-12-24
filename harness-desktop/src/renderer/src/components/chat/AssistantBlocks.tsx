import { Fragment } from 'react';
import type { AssistantBlock } from '../../lib/chat';
import { KNOWLEDGE_TOOL } from '../../lib/knowledge';
import { AGENT_TOOL, SKILL_TOOL } from '../../lib/tools';
import { useWorkspace } from '../../store';
import { AgentCard } from './AgentCard';
import { KnowledgeSources } from './KnowledgeSources';
import { Markdown } from './Markdown';
import { MemoryNotice } from './MemoryNotice';
import { SkillNotice } from './SkillNotice';
import { ThinkingBlock } from './ThinkingBlock';
import { ToolCard } from './ToolCard';

interface AssistantBlocksProps {
  blocks: readonly AssistantBlock[];
  /** More blocks may come. */
  live: boolean;
}

/** Thinking, text and tool cards of the chat or of an agent, in order. */
export function AssistantBlocks({ blocks, live }: AssistantBlocksProps) {
  const showThinking = useWorkspace((state) => state.prefs.settings.showThinking);
  return (
    <>
      {blocks.map((block, index) => {
        const last = index === blocks.length - 1;
        if (block.type === 'thinking') {
          if (!showThinking) {
            return null;
          }
          return (
            <ThinkingBlock
              // Remounts when the turn ends, so the block collapses.
              key={`${String(index)}-${live ? 'live' : 'done'}`}
              text={block.text}
              live={live}
              active={live && last}
            />
          );
        }
        if (block.type === 'memory') {
          return <MemoryNotice key={index} block={block} />;
        }
        if (block.type === 'tool' && block.name === SKILL_TOOL) {
          return <SkillNotice key={block.callId === '' ? index : block.callId} block={block} />;
        }
        if (block.type === 'tool' && block.name === AGENT_TOOL) {
          return <AgentCard key={block.callId === '' ? index : block.callId} block={block} />;
        }
        if (block.type === 'tool') {
          return (
            <Fragment key={block.callId === '' ? index : block.callId}>
              <ToolCard block={block} />
              {block.name === KNOWLEDGE_TOOL && block.result?.ok === true && (
                <KnowledgeSources output={block.result.output} />
              )}
            </Fragment>
          );
        }
        // Blocks only grow at the end, so the position is a stable key.
        return <Markdown key={index} text={block.text} live={live && last} />;
      })}
    </>
  );
}
