package dev.localllm.harness.application.model;

/**
 * How a turn is answered, which decides the base of the system prompt.
 */
public enum PromptMode {
  /** Plain chat: no tools and no base prompt. */
  CHAT,
  /** Agent loop: the base prompt explains the tools and the working directory. */
  AGENT
}
