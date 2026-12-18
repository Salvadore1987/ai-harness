package dev.localllm.harness.application.model;

/**
 * One entry of a session transcript, in the order the session went.
 *
 * <p>Unlike the history sent to the model, a transcript keeps the messages a compaction replaced
 * and the stored reasoning of the turns.
 */
public sealed interface TranscriptEntry
    permits TranscriptEntry.Message, TranscriptEntry.Compaction, TranscriptEntry.Thinking {

  /**
   * A stored message.
   *
   * @param message the message as it is stored
   */
  record Message(ChatMessage message) implements TranscriptEntry {
  }

  /**
   * The point where the history was compacted: from here on the model saw the summary instead
   * of the messages before it.
   *
   * @param summary summary of the replaced messages, empty if they were dropped without one
   */
  record Compaction(String summary) implements TranscriptEntry {
  }

  /**
   * Reasoning of the model; it precedes the assistant message it led to.
   *
   * @param content reasoning text
   */
  record Thinking(String content) implements TranscriptEntry {
  }
}
