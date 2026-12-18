package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Asks for memory entries.
 *
 * @param workingDirectory directory of the session: the global entries and those of its
 *     project; {@code null} lists the whole memory
 */
public record ListMemoryCriteria(@Nullable Path workingDirectory) {
}
