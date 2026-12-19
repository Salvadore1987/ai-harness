package dev.localllm.harness.adapter.claudecode.protocol;

import org.jspecify.annotations.Nullable;

import tools.jackson.databind.JsonNode;

import dev.localllm.harness.adapter.claudecode.dto.ResultEventDto;

/**
 * One line of the stdout of Claude Code, as far as the harness needs it.
 */
public sealed interface StreamEvent {

  /**
   * {@code system/init}, sent at the start of every turn.
   *
   * @param sessionId Claude Code session
   */
  record SessionInit(String sessionId) implements StreamEvent {
  }

  /** {@code message_start}: a new model message of the turn begins. */
  record MessageStart() implements StreamEvent {
  }

  /**
   * {@code text_delta} of the answer.
   *
   * @param text fragment
   */
  record TextDelta(String text) implements StreamEvent {
  }

  /**
   * {@code thinking_delta}: a fragment of the reasoning summary.
   *
   * @param text fragment
   */
  record ThinkingDelta(String text) implements StreamEvent {
  }

  /**
   * {@code system/api_retry}: a failed API request is repeated.
   *
   * @param attempt number of the attempt
   * @param maxRetries attempts allowed
   * @param error why the request failed, {@code null} if not given
   */
  record ApiRetry(int attempt, int maxRetries, @Nullable String error) implements StreamEvent {
  }

  /**
   * {@code system/compact_boundary}: Claude Code compacted its history.
   *
   * @param preTokens tokens before
   * @param postTokens tokens after
   */
  record CompactBoundary(int preTokens, int postTokens) implements StreamEvent {
  }

  /**
   * {@code result}: the turn ended.
   *
   * @param result the event
   */
  record Result(ResultEventDto result) implements StreamEvent {
  }

  /**
   * {@code control_response} to a control request of the harness.
   *
   * @param requestId id of the request
   * @param success whether the request succeeded
   * @param error why it failed, {@code null} on success
   * @param response the answer, an empty object if there is none
   */
  record ControlResponse(String requestId, boolean success, @Nullable String error,
      JsonNode response) implements StreamEvent {
  }

  /**
   * Any other line: status, rate limits, assistant snapshots, tool results, unknown types.
   *
   * @param type value of {@code type}
   */
  record Ignored(String type) implements StreamEvent {
  }

  /**
   * The process closed its stdout.
   */
  record EndOfStream() implements StreamEvent {
  }
}
