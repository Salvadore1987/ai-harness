package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * A model loaded into memory.
 *
 * @param name model tag
 * @param sizeBytes memory taken
 * @param vramBytes part of it in video memory
 * @param contextLength context window, {@code null} when unknown
 * @param expiresAt when it is unloaded, ISO-8601 in UTC, {@code null} when unknown
 * @param pid process of the model, {@code null} when unknown
 */
public record RunningModelDto(
    String name,
    long sizeBytes,
    long vramBytes,
    @Nullable Integer contextLength,
    @Nullable String expiresAt,
    @Nullable Long pid) {
}
