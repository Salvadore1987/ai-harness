package dev.localllm.harness.application.dto.result;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowScope;

/**
 * A workflow file with its mistakes.
 *
 * @param name workflow name
 * @param scope where the file lives
 * @param definition the workflow, {@code null} if the file cannot be read
 * @param error why the file cannot be read, {@code null} if it can
 * @param revision revision to base a change on
 * @param problems broken rules
 * @param comments whether the file has YAML comments, which saving drops
 */
public record WorkflowResult(
    String name,
    WorkflowScope scope,
    @Nullable WorkflowDefinition definition,
    @Nullable String error,
    String revision,
    List<WorkflowProblem> problems,
    boolean comments) {
}
