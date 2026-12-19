package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Which knowledge collections to list.
 *
 * @param workingDirectory directory of the session; {@code null} for every collection
 */
public record ListCollectionsCriteria(@Nullable Path workingDirectory) {
}
