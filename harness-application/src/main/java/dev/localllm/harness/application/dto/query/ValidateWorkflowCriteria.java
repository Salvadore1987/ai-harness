package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowDefinition;

/**
 * Which workflow to check.
 *
 * @param definition the workflow, stored or not
 * @param workingDirectory directory of the session, tells the visible agents; {@code null} for the
 *     global agents
 */
public record ValidateWorkflowCriteria(WorkflowDefinition definition,
    @Nullable Path workingDirectory) {
}
