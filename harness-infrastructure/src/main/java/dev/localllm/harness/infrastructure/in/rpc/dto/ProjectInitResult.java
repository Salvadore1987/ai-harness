package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Result of {@code project.init}.
 *
 * @param turnId the agent turn that writes the rules; {@code null} when no model was asked
 * @param outcome {@code agent_turn}, {@code template_created} or {@code file_kept}
 * @param path absolute path of the project {@code INIT.md}
 */
public record ProjectInitResult(@Nullable String turnId, String outcome, String path) {
}
