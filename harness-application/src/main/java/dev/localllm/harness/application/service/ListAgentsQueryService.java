package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.query.ListAgentsCriteria;
import dev.localllm.harness.application.dto.result.AgentSummaryResult;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.port.in.ListAgentsQuery;

/**
 * Lists the agents a session sees.
 */
public class ListAgentsQueryService implements ListAgentsQuery {

  private final AgentCatalog agentCatalog;
  private final AgentValidator validator;
  private final AgentApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param agentCatalog agents of the session
   * @param validator finds the mistakes
   * @param mapper builds the result
   */
  public ListAgentsQueryService(AgentCatalog agentCatalog, AgentValidator validator,
      AgentApplicationMapper mapper) {
    this.agentCatalog = agentCatalog;
    this.validator = validator;
    this.mapper = mapper;
  }

  @Override
  public List<AgentSummaryResult> execute(ListAgentsCriteria criteria) {
    Path workingDirectory = criteria.workingDirectory();
    return agentCatalog.visible(workingDirectory).stream()
        .map(descriptor -> mapper.toSummaryResult(descriptor,
            problems(descriptor.agent().definition(), workingDirectory)))
        .toList();
  }

  private int problems(@Nullable AgentDefinition definition, Path workingDirectory) {
    return definition == null ? 0 : (int) validator.validate(definition, workingDirectory)
        .stream().filter(AgentProblem::blocking).count();
  }
}
