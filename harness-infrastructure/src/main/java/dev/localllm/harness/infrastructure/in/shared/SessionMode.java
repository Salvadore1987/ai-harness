package dev.localllm.harness.infrastructure.in.shared;

/**
 * How user messages are handled.
 */
public enum SessionMode {
  /** Plain chat: the model answers without tools. */
  CHAT,
  /** Agent loop: the model may call tools before answering. */
  AGENT
}
