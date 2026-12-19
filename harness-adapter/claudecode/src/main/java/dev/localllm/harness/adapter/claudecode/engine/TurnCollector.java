package dev.localllm.harness.adapter.claudecode.engine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.adapter.claudecode.protocol.StreamEvent;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Streams the events of a turn to the feed and keeps the text of the current model message,
 * which is the answer of a turn that was interrupted.
 */
final class TurnCollector {

  private static final Logger log = LoggerFactory.getLogger(TurnCollector.class);

  private final TurnOutputPort output;
  private final boolean thinkingEnabled;
  private final StringBuilder message = new StringBuilder();

  /**
   * Creates the collector of one turn.
   *
   * @param output the feed
   * @param thinkingEnabled whether the reasoning summary is shown
   */
  TurnCollector(TurnOutputPort output, boolean thinkingEnabled) {
    this.output = output;
    this.thinkingEnabled = thinkingEnabled;
  }

  /**
   * Takes one event of the turn.
   *
   * @param event the event
   */
  void accept(StreamEvent event) {
    switch (event) {
      case StreamEvent.MessageStart _ -> message.setLength(0);
      case StreamEvent.TextDelta delta -> {
        message.append(delta.text());
        output.onContent(delta.text());
      }
      case StreamEvent.ThinkingDelta delta -> {
        if (thinkingEnabled && !delta.text().isEmpty()) {
          output.onThinking(delta.text());
        }
      }
      case StreamEvent.ApiRetry retry -> log.warn("Claude Code repeats an API request: {} of {}{}",
          retry.attempt(), retry.maxRetries(), retry.error() == null ? "" : ": " + retry.error());
      default -> {
        // Status, snapshots and tool results are not shown: the tools appear through the gateway.
      }
    }
  }

  /**
   * Text of the current model message so far.
   *
   * @return text, empty if the message has none
   */
  String partialAnswer() {
    return message.toString();
  }
}
