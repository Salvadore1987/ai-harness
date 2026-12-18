package dev.localllm.harness.application.model;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Memory to export, without formatting.
 *
 * @param entries entries, global first, then by project
 * @param project the project whose memory is exported with the global one; {@code null} for
 *     the whole memory
 * @param exportedAt time of the export
 */
public record MemoryDocument(List<MemoryEntry> entries, @Nullable Path project,
    Instant exportedAt) {
}
