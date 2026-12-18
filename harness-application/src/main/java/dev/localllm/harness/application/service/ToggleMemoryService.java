package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.ToggleMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryToggleResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.port.in.ToggleMemoryUseCase;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.port.out.SessionSettingsPort;

/**
 * Stores the memory switch of a session that already has a stored turn. A session without one
 * has no file yet: its first turn stores the switch.
 */
public class ToggleMemoryService implements ToggleMemoryUseCase {

  private final SessionCatalogPort sessionCatalogPort;
  private final SessionSettingsPort sessionSettingsPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param sessionCatalogPort tells whether the session is stored
   * @param sessionSettingsPort stores the switch
   * @param mapper builds the result
   */
  public ToggleMemoryService(SessionCatalogPort sessionCatalogPort,
      SessionSettingsPort sessionSettingsPort, TurnApplicationMapper mapper) {
    this.sessionCatalogPort = sessionCatalogPort;
    this.sessionSettingsPort = sessionSettingsPort;
    this.mapper = mapper;
  }

  @Override
  public MemoryToggleResult execute(ToggleMemoryCommand command) {
    if (sessionCatalogPort.find(command.sessionId()).isPresent()) {
      sessionSettingsPort.saveMemoryEnabled(command.sessionId(), command.enabled());
    }
    return mapper.toMemoryToggleResult(command);
  }
}
