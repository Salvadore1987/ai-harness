package dev.localllm.harness.infrastructure.in.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Reads the role of an agent from {@code --prompt-file}.
 */
final class AgentRoles {

  private AgentRoles() {
  }

  /**
   * Reads the file.
   *
   * @param file UTF-8 text file, {@code null} if the option is not given
   * @return its text, {@code null} without a file
   * @throws UnreadablePromptFileException if the file cannot be read
   */
  static @Nullable String read(@Nullable Path file) {
    if (file == null) {
      return null;
    }
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new UnreadablePromptFileException(file, e);
    }
  }
}
