package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.DeleteSessionCommand;
import dev.localllm.harness.application.exception.ActiveSessionDeletionException;
import dev.localllm.harness.application.exception.SessionNotFoundException;
import dev.localllm.harness.application.port.in.DeleteSessionUseCase;
import dev.localllm.harness.application.port.out.SessionCatalogPort;

/**
 * Deletes one stored session; the session in use stays, as with a purge.
 */
public class DeleteSessionService implements DeleteSessionUseCase {

  private final SessionCatalogPort sessionCatalogPort;

  /**
   * Creates the service.
   *
   * @param sessionCatalogPort stored session metadata and messages
   */
  public DeleteSessionService(SessionCatalogPort sessionCatalogPort) {
    this.sessionCatalogPort = sessionCatalogPort;
  }

  @Override
  public void execute(DeleteSessionCommand command) {
    if (command.sessionId().equals(command.currentSessionId())) {
      throw new ActiveSessionDeletionException(command.sessionId().toString());
    }
    if (sessionCatalogPort.find(command.sessionId()).isEmpty()) {
      throw new SessionNotFoundException(command.sessionId().toString());
    }
    sessionCatalogPort.delete(command.sessionId());
  }
}
