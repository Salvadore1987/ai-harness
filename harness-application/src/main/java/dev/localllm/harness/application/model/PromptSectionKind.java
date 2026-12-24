package dev.localllm.harness.application.model;

/**
 * Parts of the request the context window is shared between.
 */
public enum PromptSectionKind {
  /** Base system prompt of the mode. */
  BASE,
  /** Role of the agent. */
  AGENT,
  /** Full text of the skills of the agent. */
  AGENT_SKILLS,
  /** Rules from the {@code INIT.md} files. */
  INSTRUCTIONS,
  /** Names and descriptions of the skills. */
  SKILLS,
  /** Long-term memory entries. */
  MEMORY,
  /** Knowledge base: its collections, or the fragments found for the question. */
  KNOWLEDGE,
  /** Stored conversation, including the compaction summary. */
  HISTORY
}
