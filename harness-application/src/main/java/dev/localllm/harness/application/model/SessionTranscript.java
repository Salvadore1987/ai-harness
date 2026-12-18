package dev.localllm.harness.application.model;

import java.time.Instant;
import java.util.List;

/**
 * A stored session prepared for export, without any formatting.
 *
 * @param session session metadata
 * @param entries messages, compactions and reasoning in the order the session went
 * @param exportedAt time of the export
 * @param memory memory entries to add at the end; empty when not requested
 */
public record SessionTranscript(
    SessionInfo session,
    List<TranscriptEntry> entries,
    Instant exportedAt,
    List<MemoryEntry> memory) {

  /**
   * Makes the entry list immutable.
   *
   * @param session session metadata
   * @param entries transcript entries
   * @param exportedAt time of the export
   * @param memory memory entries
   */
  public SessionTranscript {
    entries = List.copyOf(entries);
    memory = List.copyOf(memory);
  }
}
