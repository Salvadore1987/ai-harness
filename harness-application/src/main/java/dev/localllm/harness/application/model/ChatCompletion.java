package dev.localllm.harness.application.model;

import java.time.Duration;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Outcome of one streamed model turn.
 *
 * @param content answer text received so far (complete unless the turn was cut short)
 * @param status how the turn ended
 * @param usage token counters, {@link TokenUsage#EMPTY} if the server sent none
 * @param elapsed wall-clock duration of the turn
 * @param toolCalls tool calls requested by the model, empty for a final answer
 * @param toolCallError why a tool call written as text could not be read, {@code null} if
 *     there was none or it was read
 * @param providerState data the provider needs back with this answer in the history, such as
 *     signed thinking blocks; {@code null} if it needs none
 */
public record ChatCompletion(
    String content,
    TurnStatus status,
    TokenUsage usage,
    Duration elapsed,
    List<ToolCall> toolCalls,
    @Nullable String toolCallError,
    @Nullable ProviderState providerState) {

  private static final String CANCELLED_MARKER = "\n[cancelled]";
  private static final String INTERRUPTED_MARKER = "\n[interrupted]";

  /**
   * Makes the tool call list immutable.
   *
   * @param content answer text
   * @param status how the turn ended
   * @param usage token counters
   * @param elapsed wall-clock duration
   * @param toolCalls requested tool calls
   * @param toolCallError why a tool call could not be read
   * @param providerState data the provider needs back
   */
  public ChatCompletion {
    toolCalls = List.copyOf(toolCalls);
  }

  /**
   * The outcome of a turn cancelled before the model was asked.
   *
   * @return an empty cancelled answer
   */
  public static ChatCompletion cancelledBeforeStart() {
    return new ChatCompletion("", TurnStatus.CANCELLED, TokenUsage.EMPTY, Duration.ZERO);
  }

  /**
   * Creates the outcome of a turn without provider data.
   *
   * @param content answer text
   * @param status how the turn ended
   * @param usage token counters
   * @param elapsed wall-clock duration
   * @param toolCalls requested tool calls
   * @param toolCallError why a tool call could not be read
   */
  public ChatCompletion(String content, TurnStatus status, TokenUsage usage, Duration elapsed,
      List<ToolCall> toolCalls, @Nullable String toolCallError) {
    this(content, status, usage, elapsed, toolCalls, toolCallError, null);
  }

  /**
   * Creates the outcome of a turn whose tool calls, if any, were read.
   *
   * @param content answer text
   * @param status how the turn ended
   * @param usage token counters
   * @param elapsed wall-clock duration
   * @param toolCalls requested tool calls
   */
  public ChatCompletion(String content, TurnStatus status, TokenUsage usage, Duration elapsed,
      List<ToolCall> toolCalls) {
    this(content, status, usage, elapsed, toolCalls, null, null);
  }

  /**
   * Creates the outcome of a turn without tool calls.
   *
   * @param content answer text
   * @param status how the turn ended
   * @param usage token counters
   * @param elapsed wall-clock duration
   */
  public ChatCompletion(String content, TurnStatus status, TokenUsage usage, Duration elapsed) {
    this(content, status, usage, elapsed, List.of(), null, null);
  }

  /**
   * Answer text as it is stored in the history: a cut-short answer is marked so that the model
   * knows it was not finished.
   *
   * @return content with a status marker
   */
  public String historyContent() {
    return switch (status) {
      case COMPLETED -> content;
      case CANCELLED -> content + CANCELLED_MARKER;
      case INTERRUPTED -> content + INTERRUPTED_MARKER;
    };
  }

  /**
   * How a turn ended, read from the answer as {@link #historyContent()} stored it.
   *
   * @param stored stored answer text
   * @return {@link TurnStatus#CANCELLED} or {@link TurnStatus#INTERRUPTED} for a marked answer,
   *     otherwise {@link TurnStatus#COMPLETED}
   */
  public static TurnStatus storedStatus(String stored) {
    if (marked(stored, CANCELLED_MARKER)) {
      return TurnStatus.CANCELLED;
    }
    if (marked(stored, INTERRUPTED_MARKER)) {
      return TurnStatus.INTERRUPTED;
    }
    return TurnStatus.COMPLETED;
  }

  /**
   * The answer as {@link #historyContent()} stored it, without its status marker: what the user
   * saw.
   *
   * @param stored stored answer text
   * @return text without the marker
   */
  public static String storedAnswer(String stored) {
    return switch (storedStatus(stored)) {
      case COMPLETED -> stored;
      case CANCELLED -> stripMarker(stored, CANCELLED_MARKER);
      case INTERRUPTED -> stripMarker(stored, INTERRUPTED_MARKER);
    };
  }

  /** The marker ends the text; a stored answer that was empty may have lost its line break. */
  private static boolean marked(String stored, String marker) {
    return stored.endsWith(marker) || stored.equals(marker.strip());
  }

  private static String stripMarker(String stored, String marker) {
    return stored.endsWith(marker)
        ? stored.substring(0, stored.length() - marker.length()) : "";
  }
}
