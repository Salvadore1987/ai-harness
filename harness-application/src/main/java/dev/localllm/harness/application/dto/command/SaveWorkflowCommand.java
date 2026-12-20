package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Writes a workflow file.
 *
 * @param definition the workflow, maybe a draft with mistakes
 * @param scope where the file lives
 * @param workingDirectory directory of the session
 * @param revision revision the change is based on, {@code null} for a new file
 */
public record SaveWorkflowCommand(
    WorkflowDefinition definition,
    WorkflowScope scope,
    Path workingDirectory,
    @Nullable String revision) {
}
