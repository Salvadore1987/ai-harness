package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.DeleteSessionCommand;

/**
 * Deletes one stored session.
 */
public interface DeleteSessionUseCase {

  /**
   * Deletes the session with its messages.
   *
   * @param command session to delete and the session in use
   * @throws dev.localllm.harness.application.exception.SessionNotFoundException if the session
   *     is not stored
   * @throws dev.localllm.harness.application.exception.ActiveSessionDeletionException if it is
   *     the session in use
   */
  void execute(DeleteSessionCommand command);
}
