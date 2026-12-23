package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.DeleteAgentCommand;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.port.in.DeleteAgentUseCase;
import dev.localllm.harness.application.port.out.AgentCatalogPort;

/**
 * Deletes an agent file.
 */
public class DeleteAgentService implements DeleteAgentUseCase {

  private final AgentCatalog agentCatalog;
  private final AgentCatalogPort catalogPort;

  /**
   * Creates the service.
   *
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   */
  public DeleteAgentService(
      AgentCatalog agentCatalog,
      AgentCatalogPort catalogPort) {
    this.agentCatalog = agentCatalog;
    this.catalogPort = catalogPort;
  }

  @Override
  public boolean execute(DeleteAgentCommand command) {
    return catalogPort.delete(new AgentName(command.name()),
        agentCatalog.project(command.scope(), command.workingDirectory()));
  }
}
