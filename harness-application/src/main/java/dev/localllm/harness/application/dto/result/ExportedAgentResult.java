package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Exported agent.
 *
 * @param markdown the agent file
 * @param file absolute path of the written file; {@code null} if no file was requested
 * @param foreignModel whether the file names a model that Claude Code does not know
 */
public record ExportedAgentResult(String markdown, @Nullable Path file, boolean foreignModel) {
}
