package dev.localllm.harness.application.port.out;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;

/**
 * Workflow files: the global ones and those of a project.
 */
public interface WorkflowCatalogPort {

  /**
   * Lists the workflows a project sees. A project file hides the global one of the same name,
   * also when it cannot be read.
   *
   * @param project project directory, {@code null} for the global workflows only
   * @return workflows sorted by name, unreadable files included
   */
  List<StoredWorkflow> list(@Nullable Path project);

  /**
   * Reads a workflow.
   *
   * @param name its name
   * @param project project directory, {@code null} for a global workflow
   * @return the workflow, empty if there is no such file
   */
  Optional<StoredWorkflow> find(WorkflowName name, @Nullable Path project);

  /**
   * Writes a workflow.
   *
   * @param name its name
   * @param definition the workflow
   * @param project project directory, {@code null} for a global workflow
   * @param revision revision the change is based on, {@code null} for a new file
   * @return the new revision
   * @throws dev.localllm.harness.application.exception.WorkflowConflictException if the file has
   *     another revision
   */
  String save(WorkflowName name, WorkflowDefinition definition, @Nullable Path project,
      @Nullable String revision);

  /**
   * Deletes a workflow file.
   *
   * @param name its name
   * @param project project directory, {@code null} for a global workflow
   * @return whether there was one
   */
  boolean delete(WorkflowName name, @Nullable Path project);
}
