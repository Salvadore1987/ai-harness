package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Which workflow to read.
 *
 * @param name workflow name
 * @param scope where the file lives
 * @param workingDirectory directory of the session
 */
public record GetWorkflowCriteria(String name, WorkflowScope scope, Path workingDirectory) {
}
