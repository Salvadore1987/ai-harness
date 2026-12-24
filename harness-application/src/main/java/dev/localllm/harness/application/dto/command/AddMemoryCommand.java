package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.MemoryScope;

/**
 * Saves a fact to the long-term memory.
 *
 * @param scope who sees it
 * @param workingDirectory directory of the session; a project entry belongs to its project
 * @param text the fact
 * @param agent agent whose own memory it belongs to; {@code null} for the shared one
 */
public record AddMemoryCommand(MemoryScope scope, Path workingDirectory, String text,
    @Nullable String agent) {
}
