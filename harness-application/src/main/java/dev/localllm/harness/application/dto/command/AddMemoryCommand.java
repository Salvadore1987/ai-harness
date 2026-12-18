package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.MemoryScope;

/**
 * Saves a fact to the long-term memory.
 *
 * @param scope who sees it
 * @param workingDirectory directory of the session; a project entry belongs to its project
 * @param text the fact
 */
public record AddMemoryCommand(MemoryScope scope, Path workingDirectory, String text) {
}
