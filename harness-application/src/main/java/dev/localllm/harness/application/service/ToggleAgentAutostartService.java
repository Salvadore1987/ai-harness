package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.ToggleAgentAutostartCommand;
import dev.localllm.harness.application.dto.result.AgentAutostartResult;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.port.in.ToggleAgentAutostartUseCase;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.port.out.SessionSettingsPort;

/**
 * Stores the autostart switch of a session that already has a stored turn. A session without one
 * has no file yet: its first turn stores the switch.
 */
public class ToggleAgentAutostartService implements ToggleAgentAutostartUseCase {

  private final SessionCatalogPort sessionCatalogPort;
  private final SessionSettingsPort sessionSettingsPort;
  private final AgentApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param sessionCatalogPort tells whether the session is stored
   * @param sessionSettingsPort stores the switch
   * @param mapper builds the result
   */
  public ToggleAgentAutostartService(SessionCatalogPort sessionCatalogPort,
      SessionSettingsPort sessionSettingsPort, AgentApplicationMapper mapper) {
    this.sessionCatalogPort = sessionCatalogPort;
    this.sessionSettingsPort = sessionSettingsPort;
    this.mapper = mapper;
  }

  @Override
  public AgentAutostartResult execute(ToggleAgentAutostartCommand command) {
    if (sessionCatalogPort.find(command.sessionId()).isPresent()) {
      sessionSettingsPort.saveAgentAutostart(command.sessionId(), command.enabled());
    }
    return mapper.toAgentAutostartResult(command);
  }
}
