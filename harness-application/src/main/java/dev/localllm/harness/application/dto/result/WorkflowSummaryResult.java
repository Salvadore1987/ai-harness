package dev.localllm.harness.application.dto.result;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowScope;

/**
 * A workflow in a list.
 *
 * @param name workflow name
 * @param description what it is for
 * @param scope where the file lives
 * @param problems number of broken rules
 * @param error why the file cannot be read, {@code null} if it can
 */
public record WorkflowSummaryResult(
    String name,
    @Nullable String description,
    WorkflowScope scope,
    int problems,
    @Nullable String error) {
}
