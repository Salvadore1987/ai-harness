package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Deletes a workflow file.
 *
 * @param name workflow name
 * @param scope where the file lives
 * @param workingDirectory directory of the session
 */
public record DeleteWorkflowCommand(String name, WorkflowScope scope, Path workingDirectory) {
}
