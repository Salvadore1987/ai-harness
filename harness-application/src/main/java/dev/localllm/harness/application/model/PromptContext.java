package dev.localllm.harness.application.model;

import java.nio.file.Path;

/**
 * What the system prompt of a turn depends on.
 *
 * @param mode mode of the turn
 * @param workingDirectory directory of the session
 * @param memoryEnabled whether the long-term memory is used in this session
 * @param memoryTools whether the model gets {@code memory_save} and {@code memory_forget}
 */
public record PromptContext(
    PromptMode mode, Path workingDirectory, boolean memoryEnabled, boolean memoryTools) {

  /**
   * A context without the memory tools.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session
   * @param memoryEnabled whether the long-term memory is used in this session
   */
  public PromptContext(PromptMode mode, Path workingDirectory, boolean memoryEnabled) {
    this(mode, workingDirectory, memoryEnabled, false);
  }
}
