package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.ResumeWorkflowRunCommand;
import dev.localllm.harness.application.exception.WorkflowNotFoundException;
import dev.localllm.harness.application.exception.WorkflowNotRunnableException;
import dev.localllm.harness.application.exception.WorkflowRunStateException;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.ResumeWorkflowRunUseCase;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;

/**
 * Lets a stopped run go on from its unfinished nodes, with its copy of the workflow or with the
 * file as it is now.
 */
public class ResumeWorkflowRunService implements ResumeWorkflowRunUseCase {

  private final WorkflowCatalog workflowCatalog;
  private final WorkflowCatalogPort catalogPort;
  private final WorkflowPreflight preflight;
  private final WorkflowRunSlot slot;

  /**
   * Creates the service.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   * @param preflight checks that a reloaded workflow can run
   * @param slot the run of this process
   */
  public ResumeWorkflowRunService(
      WorkflowCatalog workflowCatalog,
      WorkflowCatalogPort catalogPort,
      WorkflowPreflight preflight,
      WorkflowRunSlot slot) {
    this.workflowCatalog = workflowCatalog;
    this.catalogPort = catalogPort;
    this.preflight = preflight;
    this.slot = slot;
  }

  @Override
  public void execute(ResumeWorkflowRunCommand command) {
    slot.begin(command.runId(), run -> {
      if (run.status() == WorkflowRunStatus.COMPLETED
          || run.status() == WorkflowRunStatus.WAITING) {
        throw new WorkflowRunStateException(run.id(), "a run that is " + run.status()
            + " cannot be resumed");
      }
      return (command.reload() ? reload(run) : run).resumed();
    });
  }

  private WorkflowRun reload(WorkflowRun run) {
    String name = run.definition().name();
    StoredWorkflow workflow = read(run, new WorkflowName(name))
        .orElseThrow(() -> new WorkflowNotFoundException(name));
    WorkflowDefinition definition = workflow.definition();
    if (definition == null) {
      throw new WorkflowNotRunnableException(name, String.valueOf(workflow.error()));
    }
    WorkflowPreflight.Passed checked = preflight.check(definition, run.workingDirectory());
    run.nodes().keySet().forEach(node -> checkKept(run, definition, node));
    run.active().forEach(node -> checkKept(run, definition, node));
    return run.reloaded(workflow, checked.agents());
  }

  /** The file of the run; a run that does not know its scope looks as a start does. */
  private Optional<StoredWorkflow> read(WorkflowRun run, WorkflowName name) {
    if (run.scope() == WorkflowScope.GLOBAL) {
      return catalogPort.find(name, null);
    }
    @Nullable Path project = workflowCatalog.project(run.workingDirectory());
    Optional<StoredWorkflow> inProject = Optional.ofNullable(project)
        .flatMap(directory -> catalogPort.find(name, directory));
    return run.scope() == WorkflowScope.PROJECT ? inProject
        : inProject.or(() -> catalogPort.find(name, null));
  }

  /** A node the run entered or goes on with keeps its id and type in the new version. */
  private static void checkKept(WorkflowRun run, WorkflowDefinition definition, String node) {
    WorkflowNode now = definition.nodes().get(node);
    if (now == null) {
      throw new WorkflowRunStateException(run.id(), "the new version of the workflow has no node "
          + node + ", which the run has entered");
    }
    if (now.type() != run.definitionOf(node).type()) {
      throw new WorkflowRunStateException(run.id(), "node " + node + " is a "
          + now.type().name().toLowerCase(Locale.ROOT)
          + " in the new version of the workflow, not a "
          + run.definitionOf(node).type().name().toLowerCase(Locale.ROOT));
    }
  }
}
