package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.SaveAgentCommand;
import dev.localllm.harness.application.dto.result.SavedAgentResult;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.port.in.SaveAgentUseCase;
import dev.localllm.harness.application.port.out.AgentCatalogPort;

/**
 * Writes an agent file, also one with mistakes.
 */
public class SaveAgentService implements SaveAgentUseCase {

  private final AgentCatalog agentCatalog;
  private final AgentCatalogPort catalogPort;
  private final AgentValidator validator;
  private final AgentApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   * @param validator finds the mistakes
   * @param mapper builds the result
   */
  public SaveAgentService(
      AgentCatalog agentCatalog,
      AgentCatalogPort catalogPort,
      AgentValidator validator,
      AgentApplicationMapper mapper) {
    this.agentCatalog = agentCatalog;
    this.catalogPort = catalogPort;
    this.validator = validator;
    this.mapper = mapper;
  }

  @Override
  public SavedAgentResult execute(SaveAgentCommand command) {
    AgentDefinition definition = command.definition();
    String revision = catalogPort.save(definition,
        agentCatalog.project(command.scope(), command.workingDirectory()),
        command.revision());
    return mapper.toSavedResult(revision,
        validator.validate(definition, command.workingDirectory()));
  }
}
