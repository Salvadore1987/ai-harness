package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.query.GetAgentCriteria;
import dev.localllm.harness.application.dto.result.AgentResult;
import dev.localllm.harness.application.exception.AgentNotFoundException;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.GetAgentQuery;
import dev.localllm.harness.application.port.out.AgentCatalogPort;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;

/**
 * Reads an agent with its mistakes and the workflows that use it.
 */
public class GetAgentQueryService implements GetAgentQuery {

  private final AgentCatalog agentCatalog;
  private final AgentCatalogPort catalogPort;
  private final AgentValidator validator;
  private final WorkflowCatalog workflowCatalog;
  private final WorkflowCatalogPort workflowCatalogPort;
  private final AgentApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   * @param validator finds the mistakes
   * @param workflowCatalog tells the project of the workflows
   * @param workflowCatalogPort workflow files
   * @param mapper builds the result
   */
  public GetAgentQueryService(
      AgentCatalog agentCatalog,
      AgentCatalogPort catalogPort,
      AgentValidator validator,
      WorkflowCatalog workflowCatalog,
      WorkflowCatalogPort workflowCatalogPort,
      AgentApplicationMapper mapper) {
    this.agentCatalog = agentCatalog;
    this.catalogPort = catalogPort;
    this.validator = validator;
    this.workflowCatalog = workflowCatalog;
    this.workflowCatalogPort = workflowCatalogPort;
    this.mapper = mapper;
  }

  @Override
  public AgentResult execute(GetAgentCriteria criteria) {
    AgentName name = new AgentName(criteria.name());
    Path workingDirectory = criteria.workingDirectory();
    WorkflowScope scope = criteria.scope();
    StoredAgent agent = scope == null
        ? agentCatalog.resolve(name, workingDirectory)
        : catalogPort.find(name, agentCatalog.project(scope, workingDirectory))
            .orElseThrow(() -> new AgentNotFoundException(criteria.name()));
    AgentDefinition definition = agent.definition();
    return mapper.toAgentResult(agent, workflows(name, workingDirectory), definition == null
        ? List.of() : validator.validate(definition, workingDirectory));
  }

  private List<String> workflows(AgentName name, Path workingDirectory) {
    return workflowCatalogPort.list(workflowCatalog.project(workingDirectory)).stream()
        .filter(workflow -> uses(workflow.definition(), name.value()))
        .map(StoredWorkflow::name)
        .toList();
  }

  private static boolean uses(@Nullable WorkflowDefinition workflow, String agent) {
    return workflow != null
        && workflow.nodes().values().stream().anyMatch(node -> agent.equals(node.agent()));
  }
}
