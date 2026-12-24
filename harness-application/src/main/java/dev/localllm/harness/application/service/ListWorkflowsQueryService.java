package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.query.ListWorkflowsCriteria;
import dev.localllm.harness.application.dto.result.WorkflowSummaryResult;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.port.in.ListWorkflowsQuery;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;

/**
 * Lists the workflows a session sees.
 */
public class ListWorkflowsQueryService implements ListWorkflowsQuery {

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
  public ListWorkflowsQueryService(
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
  public List<WorkflowSummaryResult> execute(ListWorkflowsCriteria criteria) {
    return catalogPort.list(workflowCatalog.project(criteria.workingDirectory())).stream()
        .map(workflow -> mapper.toSummaryResult(workflow,
            problems(workflow.definition(), criteria.workingDirectory())))
        .toList();
  }

  private int problems(@Nullable WorkflowDefinition definition, Path workingDirectory) {
    return definition == null ? 0 : validator.validate(definition, workingDirectory).size();
  }
}
