package dev.localllm.harness.application.model;

import java.nio.file.Path;

/**
 * What the system prompt of a turn depends on.
 *
 * @param mode mode of the turn
 * @param workingDirectory directory of the session
 * @param memoryEnabled whether the long-term memory is used in this session
 */
public record PromptContext(PromptMode mode, Path workingDirectory, boolean memoryEnabled) {
}
