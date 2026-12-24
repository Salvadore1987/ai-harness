package dev.localllm.harness.application.model;

import java.nio.file.Path;
import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * A long-term fact the model sees in every turn of the sessions it belongs to.
 *
 * @param id identifier
 * @param scope who sees it
 * @param project project directory of a {@link MemoryScope#PROJECT} entry; {@code null} for a
 *     global one
 * @param text the fact
 * @param createdAt when it was saved
 * @param updatedAt when its text last changed
 * @param agent agent whose own memory it belongs to; {@code null} for the shared one
 */
public record MemoryEntry(
    MemoryId id,
    MemoryScope scope,
    @Nullable Path project,
    String text,
    Instant createdAt,
    Instant updatedAt,
    @Nullable String agent) {

  /**
   * Returns the entry with a new text.
   *
   * @param newText new text
   * @param now time of the change
   * @return changed entry
   */
  public MemoryEntry withText(String newText, Instant now) {
    return new MemoryEntry(id, scope, project, newText, createdAt, now, agent);
  }
}
