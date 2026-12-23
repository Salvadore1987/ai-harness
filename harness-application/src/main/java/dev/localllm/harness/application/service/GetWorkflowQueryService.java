package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.dto.query.GetWorkflowCriteria;
import dev.localllm.harness.application.dto.result.WorkflowResult;
import dev.localllm.harness.application.exception.WorkflowNotFoundException;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.port.in.GetWorkflowQuery;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;

/**
 * Reads a workflow with its mistakes.
 */
public class GetWorkflowQueryService implements GetWorkflowQuery {

  private final WorkflowCatalog workflowCatalog;
  private final WorkflowCatalogPort catalogPort;
  private final WorkflowValidator validator;
  private final WorkflowApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   * @param validator finds the mistakes
   * @param mapper builds the result
   */
  public GetWorkflowQueryService(
      WorkflowCatalog workflowCatalog,
      WorkflowCatalogPort catalogPort,
      WorkflowValidator validator,
      WorkflowApplicationMapper mapper) {
    this.workflowCatalog = workflowCatalog;
    this.catalogPort = catalogPort;
    this.validator = validator;
    this.mapper = mapper;
  }

  @Override
  public WorkflowResult execute(GetWorkflowCriteria criteria) {
    WorkflowName name = new WorkflowName(criteria.name());
    Path project = workflowCatalog.project(criteria.scope(), criteria.workingDirectory());
    StoredWorkflow workflow = catalogPort.find(name, project)
        .orElseThrow(() -> new WorkflowNotFoundException(criteria.name()));
    WorkflowDefinition definition = workflow.definition();
    if (definition == null) {
      return mapper.toWorkflowResult(workflow, Map.of(), List.of());
    }
    Map<String, StoredAgent> agents = validator.agents(definition, criteria.workingDirectory());
    return mapper.toWorkflowResult(workflow, agents,
        validator.validate(definition, agents, criteria.workingDirectory()));
  }
}
