package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;

/**
 * Thrown when the file of {@code --prompt-file} is missing or is not a UTF-8 text.
 */
public class UnreadablePromptFileException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /**
   * Creates the exception.
   *
   * @param file the file
   * @param cause why it cannot be read
   */
  public UnreadablePromptFileException(Path file, Throwable cause) {
    super(file.toString(), cause);
  }
}
