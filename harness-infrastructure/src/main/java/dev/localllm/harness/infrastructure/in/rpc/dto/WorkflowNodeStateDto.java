package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * What a run knows about a node.
 *
 * @param status state of the last visit in lower case
 * @param visits number of visits
 * @param question filled prompt of a decision
 * @param answer answer of the agent or comment of the user
 * @param outcome the chosen outcome
 * @param promptTokens prompt tokens of an agent
 * @param completionTokens generated tokens of an agent
 * @param durationMs working time of an agent
 * @param failure why the last visit failed
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowNodeStateDto(
    String status,
    int visits,
    @Nullable String question,
    @Nullable String answer,
    @Nullable String outcome,
    @Nullable Integer promptTokens,
    @Nullable Integer completionTokens,
    @Nullable Long durationMs,
    @Nullable WorkflowNodeFailureDto failure) {
}
