package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A node of a workflow.
 *
 * @param type {@code agent}, {@code decision} or {@code join}
 * @param agent name of the agent that does the work, instead of a model and tools
 * @param provider provider of an agent
 * @param model model of an agent
 * @param thinking whether the agent thinks
 * @param tools tools of an agent
 * @param prompt template of the prompt or the question
 * @param outcomes targets by outcome
 * @param maxVisits visit limit, {@code null} for the default
 * @param onLimit decision the run goes to when the limit is used up, {@code null} to fail
 * @param position place on the canvas
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowNodeDto(
    @Nullable String type,
    @Nullable String agent,
    @Nullable String provider,
    @Nullable String model,
    @Nullable Boolean thinking,
    @Nullable List<String> tools,
    @Nullable String prompt,
    @Nullable Map<String, List<String>> outcomes,
    @Nullable Integer maxVisits,
    @Nullable String onLimit,
    @Nullable WorkflowPositionDto position) {
}
