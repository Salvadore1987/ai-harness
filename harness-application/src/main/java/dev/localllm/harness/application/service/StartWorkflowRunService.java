package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import dev.localllm.harness.application.dto.command.StartWorkflowRunCommand;
import dev.localllm.harness.application.dto.result.StartedWorkflowRunResult;
import dev.localllm.harness.application.exception.WorkflowNotFoundException;
import dev.localllm.harness.application.exception.WorkflowNotRunnableException;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.in.StartWorkflowRunUseCase;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;

/**
 * Checks a workflow and stores its new run.
 */
public class StartWorkflowRunService implements StartWorkflowRunUseCase {

  private final WorkflowCatalog workflowCatalog;
  private final WorkflowCatalogPort catalogPort;
  private final WorkflowPreflight preflight;
  private final WorkflowRunSlot slot;
  private final Clock clock;

  /**
   * Creates the service.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   * @param preflight checks that the workflow can run
   * @param slot the run of this process
   * @param clock source of the time
   */
  public StartWorkflowRunService(
      WorkflowCatalog workflowCatalog,
      WorkflowCatalogPort catalogPort,
      WorkflowPreflight preflight,
      WorkflowRunSlot slot,
      Clock clock) {
    this.workflowCatalog = workflowCatalog;
    this.catalogPort = catalogPort;
    this.preflight = preflight;
    this.slot = slot;
    this.clock = clock;
  }

  @Override
  public StartedWorkflowRunResult execute(StartWorkflowRunCommand command) {
    StoredWorkflow workflow = read(command);
    WorkflowDefinition definition = Objects.requireNonNull(workflow.definition(), "definition");
    List<WorkflowProblem> warnings =
        preflight.check(definition, command.workingDirectory());
    WorkflowRun run = new WorkflowRun(WorkflowRunId.newId(), definition, workflow.scope(),
        workflow.revision(), command.workingDirectory(), command.input(), WorkflowRunStatus.RUNNING,
        List.of(Objects.requireNonNull(definition.start(), "start")), Map.of(), null,
        clock.instant(), null);
    slot.begin(run);
    return new StartedWorkflowRunResult(run.id(), warnings);
  }

  private StoredWorkflow read(StartWorkflowRunCommand command) {
    WorkflowName name = new WorkflowName(command.name());
    Path project = workflowCatalog.project(command.workingDirectory());
    StoredWorkflow workflow = Optional.ofNullable(project)
        .flatMap(directory -> catalogPort.find(name, directory))
        .or(() -> catalogPort.find(name, null))
        .orElseThrow(() -> new WorkflowNotFoundException(command.name()));
    if (workflow.definition() == null) {
      throw new WorkflowNotRunnableException(command.name(), String.valueOf(workflow.error()));
    }
    return workflow;
  }
}
