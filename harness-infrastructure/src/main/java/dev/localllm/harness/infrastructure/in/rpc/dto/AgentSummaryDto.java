package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * An agent in {@code agent.list}.
 *
 * @param name agent name
 * @param description what it is for
 * @param scope {@code global} or {@code project}
 * @param overridden whether a project agent of the same name is used instead of it
 * @param problems number of problems, warnings not counted
 * @param error why the file cannot be read
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AgentSummaryDto(
    String name,
    @Nullable String description,
    String scope,
    boolean overridden,
    int problems,
    @Nullable String error) {
}
