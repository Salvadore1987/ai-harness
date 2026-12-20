package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.ToggleKnowledgeCommand;
import dev.localllm.harness.application.dto.result.KnowledgeToggleResult;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.port.in.ToggleKnowledgeUseCase;
import dev.localllm.harness.application.port.out.KnowledgeSettingsPort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;

/**
 * Stores the knowledge base switch of a session that already has a stored turn. A session
 * without one has no file yet: its first turn stores the switch.
 */
public class ToggleKnowledgeService implements ToggleKnowledgeUseCase {

  private final SessionCatalogPort sessionCatalogPort;
  private final KnowledgeSettingsPort knowledgeSettingsPort;
  private final KnowledgeApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param sessionCatalogPort tells whether the session is stored
   * @param knowledgeSettingsPort stores the switch
   * @param mapper builds the result
   */
  public ToggleKnowledgeService(SessionCatalogPort sessionCatalogPort,
      KnowledgeSettingsPort knowledgeSettingsPort, KnowledgeApplicationMapper mapper) {
    this.sessionCatalogPort = sessionCatalogPort;
    this.knowledgeSettingsPort = knowledgeSettingsPort;
    this.mapper = mapper;
  }

  @Override
  public KnowledgeToggleResult execute(ToggleKnowledgeCommand command) {
    if (sessionCatalogPort.find(command.sessionId()).isPresent()) {
      knowledgeSettingsPort.saveKnowledgeEnabled(command.sessionId(), command.enabled());
    }
    return mapper.toKnowledgeToggleResult(command);
  }
}
