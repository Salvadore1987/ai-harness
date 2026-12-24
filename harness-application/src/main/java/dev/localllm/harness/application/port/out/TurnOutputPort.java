package dev.localllm.harness.application.port.out;

import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;

/**
 * Presents a streamed turn to the user.
 */
public interface TurnOutputPort {

  /** Name of the tool that asks the client for a new chat. */
  String CREATE_CHAT_TOOL = "chat_create";

  /**
   * Shows a fragment of the model reasoning.
   *
   * @param text reasoning fragment
   */
  void onThinking(String text);

  /**
   * Shows a fragment of the answer.
   *
   * @param text answer fragment
   */
  void onContent(String text);

  /**
   * Shows that the model called a tool; the call is executed after this returns.
   *
   * @param call the requested call
   */
  void onToolCall(ToolCall call);

  /**
   * Shows the outcome of a tool call.
   *
   * @param result outcome of the call
   */
  void onToolResult(ToolResult result);

  /**
   * Finishes the turn presentation.
   *
   * @param result summary of the finished turn
   */
  void onComplete(TurnResult result);

  /**
   * Tells the user that the history was compacted automatically after the turn.
   *
   * @param result outcome of the compaction
   */
  void onCompaction(CompactionResult result);

  /**
   * Called when the model saved or removed a memory entry during the turn.
   *
   * @param change the change
   */
  void onMemoryChanged(MemoryChangeResult change);

  /**
   * Opens the presentation of the work of an agent the model called. What the agent does goes
   * there and not to this output, also the end of its turns; its answer is the result of the call.
   *
   * @param agent the call
   * @return presentation of that agent; empty unless the client shows what an agent does
   */
  default Optional<TurnOutputPort> subAgent(SubAgentCall agent) {
    return Optional.empty();
  }

  /**
   * Called on the presentation of an agent when it has to wait for the right to change files,
   * and again when the wait is over.
   *
   * @param writer name of the agent that changes files now, {@code null} when the wait is over
   */
  default void onAgentWaiting(@Nullable String writer) {
  }

  /**
   * Called while a knowledge collection is indexed, after each document; not part of a turn.
   *
   * @param progress documents done so far
   */
  default void onKnowledgeProgress(KnowledgeProgressResult progress) {
  }

  /**
   * Shows a problem the user should know about, such as a broken settings file.
   *
   * @param message what is wrong, in the language of the user
   */
  default void onWarning(String message) {
  }

  /**
   * Tells whether the client opens a new chat when a completed turn has called
   * {@link #CREATE_CHAT_TOOL}; without that the tool is not offered.
   *
   * @return {@code false} unless the client can do it
   */
  default boolean opensChats() {
    return false;
  }
}
