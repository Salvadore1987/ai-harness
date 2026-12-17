package dev.localllm.harness.infrastructure.in.rpc;

import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.SessionNotFoundException;

/**
 * A method that works with the current session arrived before {@code session.start} or
 * {@code session.resume}. Shares the code of {@link SessionNotFoundException}.
 */
public class NoActiveSessionException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /**
   * Creates the exception.
   *
   * @param method the refused method
   */
  public NoActiveSessionException(String method) {
    super(SessionNotFoundException.CODE, "No session is active for " + method);
  }
}
