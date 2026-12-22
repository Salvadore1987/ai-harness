package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A workflow in {@code workflow.list}.
 *
 * @param name workflow name
 * @param description what it is for
 * @param scope {@code global} or {@code project}
 * @param problems number of problems
 * @param error why the file cannot be read
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowSummaryDto(
    String name,
    @Nullable String description,
    String scope,
    int problems,
    @Nullable String error) {
}
