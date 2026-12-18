package dev.localllm.harness.application.model;

import java.time.Instant;
import java.util.List;

/**
 * A stored session prepared for export, without any formatting.
 *
 * @param session session metadata
 * @param entries messages, compactions and reasoning in the order the session went
 * @param exportedAt time of the export
 */
public record SessionTranscript(
    SessionInfo session,
    List<TranscriptEntry> entries,
    Instant exportedAt) {

  /**
   * Makes the entry list immutable.
   *
   * @param session session metadata
   * @param entries transcript entries
   * @param exportedAt time of the export
   */
  public SessionTranscript {
    entries = List.copyOf(entries);
  }
}
