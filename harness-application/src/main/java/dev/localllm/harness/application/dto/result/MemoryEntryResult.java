package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;
import java.time.Instant;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.MemoryScope;

/**
 * A memory entry.
 *
 * @param id full id
 * @param shortId short form of the id, accepted wherever the id is
 * @param scope who sees it
 * @param project project directory of a project entry; {@code null} for a global one
 * @param text the fact
 * @param createdAt when it was saved
 * @param updatedAt when its text last changed
 * @param agent agent whose own memory it belongs to; {@code null} for the shared one
 */
public record MemoryEntryResult(
    String id,
    String shortId,
    MemoryScope scope,
    @Nullable Path project,
    String text,
    Instant createdAt,
    Instant updatedAt,
    @Nullable String agent) {
}
