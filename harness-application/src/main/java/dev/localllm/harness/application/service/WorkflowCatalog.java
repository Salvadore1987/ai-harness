package dev.localllm.harness.application.service;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.WorkflowRequiresProjectException;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;

/**
 * Tells where the workflows of a session live.
 */
public class WorkflowCatalog {

  private final ProjectDirectoryPort projectDirectoryPort;

  /**
   * Creates the catalog.
   *
   * @param projectDirectoryPort tells the project of a working directory
   */
  public WorkflowCatalog(ProjectDirectoryPort projectDirectoryPort) {
    this.projectDirectoryPort = projectDirectoryPort;
  }

  /**
   * Finds the project of a session.
   *
   * @param workingDirectory directory of the session
   * @return project directory, {@code null} for a chat
   */
  public @Nullable Path project(Path workingDirectory) {
    return projectDirectoryPort.project(workingDirectory).orElse(null);
  }

  /**
   * Finds the project whose files a scope means.
   *
   * @param scope the scope
   * @param workingDirectory directory of the session
   * @return project directory, {@code null} for the global scope
   * @throws WorkflowRequiresProjectException for the project scope in a chat
   */
  public @Nullable Path project(WorkflowScope scope, Path workingDirectory) {
    return scope == WorkflowScope.GLOBAL ? null
        : projectDirectoryPort.project(workingDirectory).orElseThrow(
            () -> new WorkflowRequiresProjectException(workingDirectory.toString()));
  }
}
