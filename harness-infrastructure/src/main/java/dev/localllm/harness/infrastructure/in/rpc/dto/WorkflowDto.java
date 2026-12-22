package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Result of {@code workflow.get}.
 *
 * @param name workflow name
 * @param scope {@code global} or {@code project}
 * @param definition the workflow, {@code null} if its file cannot be read
 * @param error why the file cannot be read
 * @param revision revision to save with
 * @param problems problems of the workflow
 * @param comments whether the file has YAML comments, which saving drops
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowDto(
    String name,
    String scope,
    @Nullable WorkflowDefinitionDto definition,
    @Nullable String error,
    String revision,
    List<WorkflowProblemDto> problems,
    boolean comments) {
}
