package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * A long-term memory entry.
 *
 * @param id full id
 * @param shortId short form of the id, accepted wherever the id is
 * @param scope {@code global} or {@code project}
 * @param project project directory of a project entry; {@code null} for a global one
 * @param text the fact
 * @param createdAt when it was saved, ISO-8601 in UTC
 * @param updatedAt when its text last changed, ISO-8601 in UTC
 */
public record MemoryEntryDto(
    String id,
    String shortId,
    String scope,
    @Nullable String project,
    String text,
    String createdAt,
    String updatedAt) {
}
