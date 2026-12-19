package dev.localllm.harness.infrastructure.in.cli;

import java.io.Serial;

/**
 * The person stopped answering a question of a command with Ctrl+C.
 */
public class InputCancelledException extends RuntimeException {

  @Serial
  private static final long serialVersionUID = 1L;

  /**
   * Creates the exception for a question left without an answer.
   */
  public InputCancelledException() {
    super("input cancelled");
  }

  /**
   * Creates the exception.
   *
   * @param cause interruption reported by the line reader
   */
  public InputCancelledException(Throwable cause) {
    super("input cancelled", cause);
  }
}
