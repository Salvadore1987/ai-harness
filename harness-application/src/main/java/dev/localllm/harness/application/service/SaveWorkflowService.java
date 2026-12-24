package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.SaveWorkflowCommand;
import dev.localllm.harness.application.dto.result.SavedWorkflowResult;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.port.in.SaveWorkflowUseCase;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;

/**
 * Writes a workflow file, also one with mistakes.
 */
public class SaveWorkflowService implements SaveWorkflowUseCase {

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
  public SaveWorkflowService(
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
  public SavedWorkflowResult execute(SaveWorkflowCommand command) {
    WorkflowDefinition definition = command.definition();
    String revision = catalogPort.save(new WorkflowName(definition.name()), definition,
        workflowCatalog.project(command.scope(), command.workingDirectory()),
        command.revision());
    return mapper.toSavedResult(revision,
        validator.validate(definition, command.workingDirectory()));
  }
}
