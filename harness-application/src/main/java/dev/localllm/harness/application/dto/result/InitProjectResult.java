package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.InitOutcome;

/**
 * Outcome of {@code /init}.
 *
 * @param outcome what was done
 * @param file absolute path of the project {@code INIT.md}
 * @param turn the agent turn; {@code null} when no model was asked
 */
public record InitProjectResult(InitOutcome outcome, Path file, @Nullable TurnResult turn) {
}
