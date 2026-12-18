package dev.localllm.harness.application.model;

import java.nio.file.Path;

/**
 * What the system prompt of a turn depends on.
 *
 * @param mode mode of the turn
 * @param workingDirectory directory of the session
 * @param memoryEnabled whether the long-term memory is used in this session
 * @param memoryTools whether the model gets {@code memory_save} and {@code memory_forget}
 * @param skillTool whether the model gets the {@code skill} tool when the session sees skills
 */
public record PromptContext(PromptMode mode, Path workingDirectory, boolean memoryEnabled,
    boolean memoryTools, boolean skillTool) {

  /**
   * A context without the {@code skill} tool.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session
   * @param memoryEnabled whether the long-term memory is used in this session
   * @param memoryTools whether the model gets the memory tools
   */
  public PromptContext(PromptMode mode, Path workingDirectory, boolean memoryEnabled,
      boolean memoryTools) {
    this(mode, workingDirectory, memoryEnabled, memoryTools, false);
  }

  /**
   * A context without the memory tools and the {@code skill} tool.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session
   * @param memoryEnabled whether the long-term memory is used in this session
   */
  public PromptContext(PromptMode mode, Path workingDirectory, boolean memoryEnabled) {
    this(mode, workingDirectory, memoryEnabled, false, false);
  }
}
