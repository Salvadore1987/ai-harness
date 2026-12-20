package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.DeleteWorkflowCommand;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.port.in.DeleteWorkflowUseCase;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;

/**
 * Deletes a workflow file.
 */
public class DeleteWorkflowService implements DeleteWorkflowUseCase {

  private final WorkflowCatalog workflowCatalog;
  private final WorkflowCatalogPort catalogPort;

  /**
   * Creates the service.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   */
  public DeleteWorkflowService(
      WorkflowCatalog workflowCatalog,
      WorkflowCatalogPort catalogPort) {
    this.workflowCatalog = workflowCatalog;
    this.catalogPort = catalogPort;
  }

  @Override
  public boolean execute(DeleteWorkflowCommand command) {
    return catalogPort.delete(new WorkflowName(command.name()),
        workflowCatalog.project(command.scope(), command.workingDirectory()));
  }
}
