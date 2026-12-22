package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * A workflow file.
 *
 * @param name name of the file without its extension
 * @param scope where the file lives
 * @param definition the workflow, {@code null} if the file cannot be read
 * @param error why the file cannot be read, {@code null} if it can
 * @param revision hash of the file, tells a file changed since it was read
 * @param comments whether the file has YAML comments, which saving drops
 */
public record StoredWorkflow(
    String name,
    WorkflowScope scope,
    @Nullable WorkflowDefinition definition,
    @Nullable String error,
    String revision,
    boolean comments) {
}
