package dev.localllm.harness.application.dto.result;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowScope;

/**
 * An agent in a list.
 *
 * @param name agent name
 * @param description what it is for
 * @param scope where the file lives
 * @param overridden whether a project agent of the same name is used instead of it
 * @param problems number of broken rules, warnings not counted
 * @param error why the file cannot be read, {@code null} if it can
 */
public record AgentSummaryResult(
    String name,
    @Nullable String description,
    WorkflowScope scope,
    boolean overridden,
    int problems,
    @Nullable String error) {
}
