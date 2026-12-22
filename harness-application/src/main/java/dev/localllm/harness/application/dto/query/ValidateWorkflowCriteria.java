package dev.localllm.harness.application.dto.query;

import dev.localllm.harness.application.model.WorkflowDefinition;

/**
 * Which workflow to check.
 *
 * @param definition the workflow, stored or not
 */
public record ValidateWorkflowCriteria(WorkflowDefinition definition) {
}
