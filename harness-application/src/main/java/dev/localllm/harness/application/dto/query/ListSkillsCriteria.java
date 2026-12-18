package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Which skills to list.
 *
 * @param workingDirectory directory of the session; {@code null} for the global skills only
 */
public record ListSkillsCriteria(@Nullable Path workingDirectory) {
}
